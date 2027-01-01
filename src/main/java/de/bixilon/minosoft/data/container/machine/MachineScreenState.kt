/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.math.BigInteger
import java.math.BigDecimal
import java.math.MathContext

/** Exact bounded quantities, including values above signed 64-bit ranges. */
data class MachineGaugeState(val value: BigInteger, val capacity: BigInteger) {
    constructor(value: Long, capacity: Long) : this(BigInteger.valueOf(value), BigInteger.valueOf(capacity))

    init {
        require(capacity.signum() >= 0 && capacity.bitLength() <= 128) { "Machine gauge capacity must be nonnegative and at most 128 bits." }
        require(value.signum() >= 0 && value <= capacity) { "Machine gauge value must be within its capacity." }
    }

    val progress: Float get() = if (capacity.signum() == 0) 0f else BigDecimal(value).divide(BigDecimal(capacity), MathContext.DECIMAL64).toFloat()
}

data class MachineTankState(
    val id: String,
    val fluid: ResourceLocation?,
    val amount: Long,
    val capacity: Long,
) {
    init {
        require(ID_PATTERN.matches(id)) { "Invalid machine tank id: $id" }
        require(capacity > 0L) { "Machine tank capacity must be positive." }
        require(amount in 0L..capacity) { "Machine tank amount must be within its capacity." }
        require(fluid != null || amount == 0L) { "A non-empty tank must identify its fluid." }
    }

    private companion object {
        val ID_PATTERN = Regex("[a-z0-9][a-z0-9_.-]{0,127}")
    }
}

data class MachineScreenSnapshot(
    val revision: Long,
    val energy: MachineGaugeState? = null,
    val progress: MachineGaugeState? = null,
    val tanks: List<MachineTankState> = emptyList(),
    val activeTab: String = "main",
    val properties: Map<String, Long> = emptyMap(),
    val energyDecimalPlaces: Int = 0,
    val energyUnit: ResourceLocation? = null,
    val access: MachineAccessState? = null,
    /** Nonnegative energy units per game tick, scaled by energyDecimalPlaces. */
    val energyProductionPerTick: BigInteger? = null,
    val maxEnergyOutputPerTick: BigInteger? = null,
    val energyInputPerTick: BigInteger? = null,
    val chemicals: List<MachineChemicalState> = emptyList(),
    val redstoneMode: MachineRedstoneMode? = null,
    val thermal: MachineThermalState? = null,
    /** Available generation before activation/storage limits; distinct from measured production. */
    val energyPotentialPerTick: BigInteger? = null,
    val energyDomain: ResourceLocation? = null,
    val processes: List<MachineProcessState> = emptyList(),
    val sortingEnabled: Boolean? = null,
    val energyConsumptionPerTick: BigInteger? = null,
    val upgrades: MachineUpgradesState? = null,
    val containerTransferMode: ContainerTransferMode? = null,
    val ejection: MachineEjectionState? = null,
    val resourceDisposalMode: MachineResourceDisposalMode? = null,
    val security: MachineSecurityState? = null,
    val conversionDirection: MachineConversionDirection? = null,
    /** Remaining fuel ticks, independent of recipe progress. */
    val fuel: MachineGaugeState? = null,
    val energyDemand: MachineEnergyDemandState? = null,
    val resourceTarget: MachineResourceTarget? = null,
    /** Authoritatively reported activity; independent of recipe progress and block appearance. */
    val operating: Boolean? = null,
    /** World-node discovery is complete; maintenance operations may still continue. */
    val scanComplete: Boolean? = null,
    val frequency: MachineFrequencyState? = null,
    val itemRouting: MachineItemRoutingState? = null,
    val itemCatalog: MachineItemCatalogState? = null,
    val crafting: MachineCraftingState? = null,
    val quickMoveToStorage: Boolean? = null,
) {
    init {
        for (rate in listOfNotNull(energyProductionPerTick, maxEnergyOutputPerTick, energyInputPerTick, energyPotentialPerTick, energyConsumptionPerTick)) {
            require(rate.signum() >= 0 && rate.bitLength() <= 128) { "Energy rate exceeds nonnegative 128-bit range." }
        }
        require(progress == null || progress.capacity.signum() > 0) { "Recipe progress requires a positive duration." }
        require(energyDemand == null || energyUnit != null) { "An energy demand requires an explicit unit." }
        require(processes.size <= 16 && processes.map { it.id }.distinct().size == processes.size) { "Invalid machine process list." }
        require(energyDecimalPlaces in 0..8)
        require(energyDomain == null || energyUnit != null) { "An energy domain requires an explicit reference unit." }
        require(revision >= 0L) { "Machine snapshot revision must be non-negative." }
        require(chemicals.size <= MAX_CHEMICALS && chemicals.map { it.id }.distinct().size == chemicals.size) { "Invalid chemical storage list." }
        require(tanks.size <= MAX_TANKS) { "Machine snapshot exceeds $MAX_TANKS tanks." }
        require(tanks.map(MachineTankState::id).distinct().size == tanks.size) { "Machine tank ids must be unique." }
        require(properties.size <= MAX_PROPERTIES) { "Machine snapshot exceeds $MAX_PROPERTIES properties." }
        require(properties.keys.all(ID_PATTERN::matches)) { "Machine snapshot contains an invalid property id." }
        require(ID_PATTERN.matches(activeTab)) { "Invalid machine tab id: $activeTab" }
    }

    val energyQuantityUnit: de.bixilon.minosoft.modding.api.energy.EnergyUnit? = energyDomain?.let {
        de.bixilon.minosoft.modding.api.energy.EnergyUnit(it,requireNotNull(energyUnit),BigInteger.ONE,BigInteger.TEN.pow(energyDecimalPlaces))
    }

    companion object {
        const val MAX_CHEMICALS = 16
        const val MAX_TANKS = 64
        const val MAX_PROPERTIES = 1_024
        private val ID_PATTERN = Regex("[a-z0-9][a-z0-9_.-]{0,127}")
    }
}

class SynchronizedMachineScreenState(
    initial: MachineScreenSnapshot,
) {
    @Volatile
    var snapshot: MachineScreenSnapshot = initial
        private set

    @Synchronized
    fun update(candidate: MachineScreenSnapshot): Boolean {
        if (candidate.revision <= snapshot.revision) return false
        snapshot = candidate
        return true
    }
}

