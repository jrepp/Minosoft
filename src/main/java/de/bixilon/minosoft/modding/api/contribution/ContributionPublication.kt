/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.modding.api.contribution

import java.util.List.copyOf
import java.util.concurrent.atomic.AtomicReference

/**
 * Structurally immutable publication across participating registries. Preparation
 * is synchronous on the calling thread. Readers always see published state;
 * correlated reads retain one View. Values and keys must themselves be immutable.
 * Resource acquisition/retirement remains the caller's registration-scope duty.
 */
class ContributionPublication {
    /** Close traverses owned registrations or stages publication changes; other cleanup is deferred during withdrawal. */
    interface Boundary : AutoCloseable
    internal class Entry(val value: Any, val retirement: ContributionRetirement?)
    private class IncompleteCleanup : IllegalStateException("Contribution retirement failed; restart the host before another activation")
    internal class State(val revision: Long, val buckets: Map<Any, Map<Any, Entry>>)
    class View internal constructor(internal val owner: ContributionPublication, internal val state: State) {
        val revision: Long get() = state.revision
    }
    private class Preparation(val base: State) {
        var candidate = base
        var rollbackOnly = false
        var cleanupFailure: Throwable? = null
        var insertions = false
        val removals = mutableListOf<Removal>()
        val introduced = mutableListOf<Entry>()
        val retirements = mutableListOf<AutoCloseable>()
        var withdrawing = false
        var publicationFailure: Throwable? = null
    }
    private class Removal(val registry: Any, val key: Any, val entry: Entry)
    private val published = AtomicReference(State(0, emptyMap()))
    private val preparing = ThreadLocal<Preparation?>()

    fun view(): View = View(this, published.get())

    fun <K : Any, V : Any> registry(name: String, keys: Class<K>, values: Class<V>, capacity: Int,
                                   duplicate: (K) -> RuntimeException = { IllegalStateException("Duplicate contribution in $name: $it") }): Registry<K, V> {
        require(name.length in 1..128 && capacity in 1..4096)
        return Registry(name, keys, values, capacity, duplicate)
    }

    internal fun <K : Any, V : Any> callbackRegistry(name: String, keys: Class<K>, values: Class<V>, capacity: Int,
                                                    duplicate: (K) -> RuntimeException): Registry<K, V> {
        require(name.length in 1..128 && capacity in 1..4096)
        return Registry(name, keys, values, capacity, duplicate) { IllegalArgumentException("Too many callback registrations in $name") }
    }

    inner class Registry<K : Any, V : Any> internal constructor(
        private val name: String, private val keys: Class<K>, private val values: Class<V>,
        private val capacity: Int, private val duplicate: (K) -> RuntimeException,
        private val capacityFailure: () -> RuntimeException = { IllegalStateException("Contribution registry $name exceeds $capacity entries") },
    ) {
        fun get(key: K, view: View = view()): V? {
            checkView(view)
            return view.state.buckets[this]?.get(key)?.let { values.cast(it.value) }
        }

        fun values(view: View = view()): List<V> {
            checkView(view)
            return copyOf(view.state.buckets[this].orEmpty().values.map { values.cast(it.value) })
        }

        fun register(key: K, value: V): AutoCloseable = register(key, value, null)

        fun register(key: K, value: V, onRetire: (() -> Unit)?): AutoCloseable {
            keys.cast(key)
            values.cast(value)
            val entry = Entry(value, onRetire?.let(::ContributionRetirement))
            try {
                val preparation = preparing.get()
                check(preparation == null || preparation.introduced.size < MAX_ENTRIES) { "Too many prepared contributions" }
                change { state ->
                    val bucket = state.buckets[this].orEmpty()
                    if (key in bucket) throw duplicate(key)
                    if (bucket.size >= capacity) throw capacityFailure()
                    stateWith(state, this, bucket + (key to entry))
                }
                preparation?.let { it.insertions = true; it.introduced += entry }
            } catch (failure: Throwable) {
                retire(listOf(entry), failure)
                throw failure
            }
            return object : Boundary {
                override fun close() = remove(Removal(this@Registry, key, entry))
            }
        }
    }

    /** A nested failure makes the enclosing preparation rollback-only, even if caught by its caller. */
    fun <T> prepare(action: () -> T): T {
        val existing = preparing.get()
        if (existing != null) {
            try { return action() } catch (failure: Throwable) {
                existing.rollbackOnly = true
                throw failure
            }
        }
        val preparation = Preparation(published.get())
        preparing.set(preparation)
        val result: T
        try {
            result = action()
            preparation.cleanupFailure?.let { throw it }
            check(!preparation.rollbackOnly) { "Nested contribution preparation failed" }
            commit(preparation)
        } catch (failure: Throwable) {
            preparing.remove()
            preparation.publicationFailure = failure
            if (preparation.withdrawing) cleanup(preparation.retirements, failure)
            retire(preparation.introduced.asReversed(), failure)
            throw failure
        } finally { preparing.remove() }
        cleanup(preparation.retirements, null)?.let { throw it }
        return result
    }

    /** Withdraw metadata even when independent resource cleanup fails; retain that original failure. */
    fun withdraw(action: () -> Unit) {
        withdraw(action) {}
    }

    internal fun withdraw(action: () -> Unit, completed: (Throwable?) -> Unit) {
        prepare {
            val preparation = requireNotNull(preparing.get())
            preparation.withdrawing = true
            val start = preparation.retirements.size
            var failure: Throwable? = null
            val previous = withdrawal.get()
            withdrawal.set { registration ->
                if (preparation.retirements.size >= MAX_ENTRIES) {
                    val budget = IllegalStateException("Too many contribution retirement actions")
                    try { registration.close() } catch (cleanup: Throwable) {
                        if (cleanup !== budget) budget.addSuppressed(cleanup)
                    }
                    throw budget
                }
                preparation.retirements += ContributionRetirement { registration.close() }
            }
            try { action() } catch (cleanup: Throwable) { failure = cleanup }
            finally { if (previous == null) withdrawal.remove() else withdrawal.set(previous) }
            val actions = preparation.retirements.subList(start, preparation.retirements.size).toList()
            preparation.retirements.subList(start, preparation.retirements.size).clear()
            preparation.retirements += ContributionRetirement {
                val primary = failure ?: preparation.publicationFailure
                val result = cleanup(actions, primary)
                completed(result)
                result?.let { throw it }
            }
        }
    }

    private fun checkView(view: View) = require(view.owner === this) { "Contribution view belongs to another publisher" }

    private fun remove(removal: Removal) {
        val preparation = preparing.get()
        if (preparation != null) {
            check(preparation.removals.size < MAX_ENTRIES) { "Too many staged contribution removals" }
            preparation.removals += removal
            removal.entry.retirement?.let {
                check(preparation.retirements.size < MAX_ENTRIES) { "Too many contribution retirement actions" }
                preparation.retirements += it
            }
        }
        change { state -> removed(state, removal) }
        if (preparation == null) retire(listOf(removal.entry), null)?.let { throw it }
    }

    private fun retire(entries: List<Entry>, primary: Throwable?): Throwable? {
        return cleanup(entries.mapNotNull { it.retirement }, primary)
    }

    private fun cleanup(actions: List<AutoCloseable>, primary: Throwable?): Throwable? {
        var failure = primary
        var cleanupFailed = false
        for (action in actions) {
            try { action.close() } catch (cleanup: Throwable) {
                cleanupFailed = true
                val first = failure
                if (first == null) failure = cleanup
                else if (first !== cleanup) first.addSuppressed(cleanup)
            }
        }
        if (cleanupFailed) {
            val first = requireNotNull(failure)
            if (!cleanupIncomplete(first)) first.addSuppressed(IncompleteCleanup())
            preparing.get()?.let { it.rollbackOnly = true; it.cleanupFailure = first }
        }
        return failure
    }

    private fun removed(state: State, removal: Removal): State {
        val bucket = state.buckets[removal.registry] ?: return state
        if (bucket[removal.key] !== removal.entry) return state
        return stateWith(state, removal.registry, bucket - removal.key)
    }

    private fun stateWith(state: State, registry: Any, bucket: Map<Any, Entry>): State {
        val buckets = if (bucket.isEmpty()) state.buckets - registry else state.buckets + (registry to bucket)
        check(buckets.size <= MAX_REGISTRIES && buckets.values.sumOf { it.size } <= MAX_ENTRIES) { "Contribution publication exceeds its budget" }
        return State(state.revision, buckets)
    }

    private fun change(update: (State) -> State) {
        val preparation = preparing.get()
        if (preparation != null) {
            preparation.candidate = update(preparation.candidate)
            return
        }
        repeat(MAX_RETRIES) {
            val before = published.get()
            val candidate = update(before)
            if (candidate === before) return
            val next = State(Math.incrementExact(before.revision), candidate.buckets)
            if (published.compareAndSet(before, next)) return
        }
        error("Contribution publisher is busy")
    }

    private fun commit(preparation: Preparation) {
        if (preparation.candidate === preparation.base) return
        val next = State(Math.incrementExact(preparation.base.revision), preparation.candidate.buckets)
        if (published.compareAndSet(preparation.base, next)) return
        // Identity removals commute with unrelated publication and never delete replacement owners.
        check(!preparation.insertions) { "Contributions changed while preparing a candidate; retry at a host safe point" }
        repeat(MAX_RETRIES) {
            val before = published.get()
            val candidate = preparation.removals.fold(before, ::removed)
            if (candidate === before) return
            val rebased = State(Math.incrementExact(before.revision), candidate.buckets)
            if (published.compareAndSet(before, rebased)) return
        }
        error("Contribution publisher is busy during withdrawal")
    }

    companion object {
        val shared = ContributionPublication()
        private val withdrawal = ThreadLocal<((AutoCloseable) -> Unit)?>()
        internal fun deferRetirement(registration: AutoCloseable): Boolean {
            if (registration is Boundary) return false
            val defer = withdrawal.get() ?: return false
            defer(registration)
            return true
        }
        internal fun cleanupIncomplete(failure: Throwable) = failure.suppressed.any { it is IncompleteCleanup }
        private const val MAX_REGISTRIES = 128
        private const val MAX_ENTRIES = 65_536
        private const val MAX_RETRIES = 128
    }
}
