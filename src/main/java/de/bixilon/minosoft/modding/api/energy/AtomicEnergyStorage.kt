/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.energy

import java.math.BigInteger
import java.util.concurrent.atomic.AtomicLong

internal fun checkedEnergyAmount(value: BigInteger) = value.also {
    require(it.signum() >= 0 && it.bitLength() <= 128) { "Energy quantity exceeds the nonnegative 128-bit range." }
}

/** Revision tracks quantity changes; active separately reports command retirement. */
data class EnergyStorageSnapshot(val storageId: Long, val unit: EnergyUnit?, val capacity: BigInteger,
    val amount: BigInteger, val revision: Long, val active: Boolean) {
    init { require(storageId > 0 && revision >= 0); checkedEnergyAmount(capacity); require(amount in BigInteger.ZERO..capacity) }
}
data class EnergyStoragePair(val source: EnergyStorageSnapshot, val destination: EnergyStorageSnapshot)
/** Simulation amount is an estimate; committedAmount is always zero for simulation. */
data class EnergyTransferReceipt(val amount: BigInteger, val simulation: Boolean, val before: EnergyStoragePair, val after: EnergyStoragePair) {
    val committedAmount: BigInteger get() = if (simulation) BigInteger.ZERO else amount
}

/** Local authoritative stores only. Ordered private locks commit both endpoints without external callbacks. */
class AtomicEnergyStorage private constructor(private val state: State) : AutoCloseable {
    private class State(val unit: EnergyUnit?, val capacity: BigInteger, initial: BigInteger) {
        init { checkedEnergyAmount(capacity); require(initial in BigInteger.ZERO..capacity) }
        val id = sequence.getAndUpdate { Math.addExact(it,1L) }
        var amount = initial
        var revision = 0L
        var active = true
        fun snapshot() = EnergyStorageSnapshot(id,unit,capacity,amount,revision,active)
        fun requireActive() { check(active) { "Energy storage is retired." } }
    }
    constructor(unit: EnergyUnit, capacity: BigInteger, initialAmount: BigInteger = BigInteger.ZERO) : this(State(unit,capacity,initialAmount))
    val unit: EnergyUnit? get() = state.unit
    val capacity: BigInteger get() = state.capacity
    val amount: BigInteger get() = synchronized(state) { state.amount }
    fun snapshot(): EnergyStorageSnapshot = synchronized(state) { state.snapshot() }

    fun insert(maxAmount: BigInteger, simulate: Boolean = false): BigInteger = synchronized(state) {
        checkedEnergyAmount(maxAmount); state.requireActive()
        val accepted = maxAmount.min(state.capacity-state.amount)
        if (!simulate && accepted.signum() > 0) {
            val revision = Math.addExact(state.revision,1L)
            state.amount += accepted; state.revision = revision
        }
        accepted
    }
    fun extract(maxAmount: BigInteger, simulate: Boolean = false): BigInteger = synchronized(state) {
        checkedEnergyAmount(maxAmount); state.requireActive()
        val extracted = maxAmount.min(state.amount)
        if (!simulate && extracted.signum() > 0) {
            val revision = Math.addExact(state.revision,1L)
            state.amount -= extracted; state.revision = revision
        }
        extracted
    }

    fun snapshotWith(destination: AtomicEnergyStorage): EnergyStoragePair = locked(destination) {
        EnergyStoragePair(state.snapshot(),destination.state.snapshot())
    }

    fun transferTo(destination: AtomicEnergyStorage, maxAmount: BigInteger, simulate: Boolean = false): EnergyTransferReceipt {
        checkedEnergyAmount(maxAmount)
        require(state.unit != null && state.unit == destination.state.unit) { "Atomic transfer requires identical declared energy domains and quanta." }
        return locked(destination) {
            state.requireActive(); destination.state.requireActive()
            val before = EnergyStoragePair(state.snapshot(),destination.state.snapshot())
            val accepted = if (this === destination) BigInteger.ZERO else maxAmount.min(state.amount).min(destination.state.capacity-destination.state.amount)
            if (!simulate && accepted.signum() > 0) {
                // Validate both revisions before either quantity changes.
                val sourceRevision = Math.addExact(state.revision,1L)
                val destinationRevision = Math.addExact(destination.state.revision,1L)
                state.amount -= accepted; destination.state.amount += accepted
                state.revision = sourceRevision; destination.state.revision = destinationRevision
            }
            EnergyTransferReceipt(accepted,simulate,before,EnergyStoragePair(state.snapshot(),destination.state.snapshot()))
        }
    }

    private fun <T> locked(other: AtomicEnergyStorage, operation: () -> T): T {
        val first = if (state.id <= other.state.id) state else other.state
        val second = if (state.id <= other.state.id) other.state else state
        return synchronized(first) { synchronized(second) { operation() } }
    }

    /** Invalidates commands while retaining the last authoritative amount for inspection/recovery. */
    override fun close() { synchronized(state) { state.active = false } }
    companion object {
        private val sequence = AtomicLong(1L)
        internal fun untyped(capacity: BigInteger, initial: BigInteger) = AtomicEnergyStorage(State(null,capacity,initial))
    }
}
