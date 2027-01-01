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

import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import java.util.concurrent.atomic.AtomicLong

/** Typed callback storage behind published metadata. Snapshots are not execution or resource leases. */
class PublishedCallbacks<K : Any, F : Any>(
    name: String, private val keys: Class<K>, capacity: Int,
    private val publication: ContributionPublication = ContributionPublication.shared,
    duplicate: (K) -> RuntimeException = { IllegalArgumentException("Duplicate callback in $name: $it") },
) {
    private class Record(val key: Any, val id: Long)
    private val records = publication.callbackRegistry(name,keys,Record::class.java,capacity,duplicate)
    private val ids = AtomicLong()
    private val callbacks = hashMapOf<Long,QuiescentCallback<F>>()

    inner class Handle internal constructor(val key: K, private val id: Long) {
        fun <R> invoke(action: (F) -> R): R? {
            val callback = synchronized(callbacks) { callbacks[id] } ?: return null
            return callback.invoke(action)
        }
    }

    fun register(key: K, value: F): AutoCloseable = register(key,value) {}

    fun register(key: K, value: F, retired: () -> Unit): AutoCloseable {
        keys.cast(key)
        val id = ids.incrementAndGet()
        check(id > 0L) { "Callback identities exhausted" }
        val callback = QuiescentCallback(value)
        synchronized(callbacks) { callbacks[id] = callback }
        return records.register(key,Record(key,id)) { retire(id,callback,retired) }
    }

    private fun retire(id: Long, callback: QuiescentCallback<F>, retired: () -> Unit) {
        var failure: Throwable? = null
        try { callback.close() } catch (cleanup: Throwable) { failure = cleanup }
        finally { synchronized(callbacks) { callbacks.remove(id,callback) } }
        try { retired() } catch (cleanup: Throwable) {
            val first = failure
            if (first == null) failure = cleanup else if (first !== cleanup) first.addSuppressed(cleanup)
        }
        failure?.let { throw it }
    }

    fun keys(): List<K> = keys(publication.view())
    fun keys(view: ContributionPublication.View): List<K> = records.values(view).map { keys.cast(it.key) }
    fun snapshot(): List<Handle> = snapshot(publication.view())
    fun snapshot(view: ContributionPublication.View): List<Handle> = records.values(view).map { Handle(keys.cast(it.key),it.id) }
}
