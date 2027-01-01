/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.modding.api.energy.BoundedEnergyStorage
import de.bixilon.minosoft.modding.api.energy.EnergyStorage
import de.bixilon.minosoft.modding.api.energy.EnergyUnit

/** Compatibility facade; storage semantics belong to the shared host API. */
class FabricEnergyStorage private constructor(private val storage: BoundedEnergyStorage) {
    constructor(capacity: Long, initialAmount: Long = 0L) : this(BoundedEnergyStorage(capacity,initialAmount))
    constructor(unit: EnergyUnit, capacity: Long, initialAmount: Long = 0L) : this(BoundedEnergyStorage(unit,capacity,initialAmount))
    val hostStorage: EnergyStorage get() = storage
    val atomicStorage get() = storage.atomicStorage
    val capacity: Long get() = storage.capacity
    val amount: Long get() = storage.amount
    fun insert(maxAmount: Long, simulate: Boolean = false): Long = storage.insert(maxAmount,simulate)
    fun extract(maxAmount: Long, simulate: Boolean = false): Long = storage.extract(maxAmount,simulate)
}

data class FabricEnergyCapability(
    val apiId: String,
    val apiVersion: String,
) {
    fun createStorage(capacity: Long, initialAmount: Long = 0L) = FabricEnergyStorage(capacity, initialAmount)
    fun createStorage(unit: EnergyUnit, capacity: Long, initialAmount: Long = 0L) = FabricEnergyStorage(unit,capacity,initialAmount)
}

object FabricEnergyCapabilities {
    private val registry = FabricHookRegistry<FabricEnergyCapability>("energy-storage")

    fun register(owner: String, capability: FabricEnergyCapability): AutoCloseable = registry.register(owner, capability)
    fun registrations(): List<FabricHostHook<FabricEnergyCapability>> = registry.snapshot()
}
