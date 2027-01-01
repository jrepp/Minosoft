/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.energy

/**
 * Loader-independent integer storage operations. Amounts use the owning port's
 * unit; this interface alone does not establish compatibility between units.
 *
 * Simulation is a read-only estimate, not a reservation or multi-store
 * transaction. Callers must use the returned amount of an executed operation.
 */
interface EnergyStorage {
    val capacity: Long
    val amount: Long

    fun insert(maxAmount: Long, simulate: Boolean = false): Long
    fun extract(maxAmount: Long, simulate: Boolean = false): Long
}

/** Long-compatible facade over the shared atomic implementation. Untyped legacy stores cannot transfer. */
class BoundedEnergyStorage private constructor(val atomicStorage: AtomicEnergyStorage) : EnergyStorage {
    constructor(capacity: Long, initialAmount: Long = 0L) : this(AtomicEnergyStorage.untyped(capacity.toBigInteger(),initialAmount.toBigInteger()))
    constructor(unit: EnergyUnit, capacity: Long, initialAmount: Long = 0L) : this(AtomicEnergyStorage(unit,capacity.toBigInteger(),initialAmount.toBigInteger()))
    override val capacity: Long get() = atomicStorage.capacity.longValueExact()
    override val amount: Long get() = atomicStorage.amount.longValueExact()
    override fun insert(maxAmount: Long, simulate: Boolean): Long = atomicStorage.insert(maxAmount.toBigInteger(),simulate).longValueExact()
    override fun extract(maxAmount: Long, simulate: Boolean): Long = atomicStorage.extract(maxAmount.toBigInteger(),simulate).longValueExact()
}
