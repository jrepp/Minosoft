/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineChemicalState
import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy
import java.math.BigDecimal
import java.math.RoundingMode

/** Ten original trackers; reported production follows the original UI's rounded burn-rate calculation. */
internal class MekanismGasGeneratorProperties(private val limits: MekanismGasGeneratorConfigurations.Limits, gases: Map<Int, ResourceLocation>) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE, Kind.GAS,
        Kind.ENERGY, Kind.ENERGY, Kind.ENERGY, Kind.ENERGY, Kind.REAL, Kind.INTEGER), gasRegistry = gases, gasCapacity = limits.fuelCapacity)
    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3)
        val usage = values.real(8)
        val burnTicks = values.number(9)
        require(usage in 0.0..256.0 && burnTicks in 0..Int.MAX_VALUE.toLong()) { "Invalid generator fuel rate." }
        val production = BigDecimal(values.energyWide(6)).multiply(BigDecimal.valueOf(usage)).setScale(0, RoundingMode.DOWN).toBigIntegerExact()
            .min(MekanismGasGeneratorConfigurations.MAX_ENERGY).multiply(burnTicks.toBigInteger()).min(MekanismGasGeneratorConfigurations.MAX_ENERGY)
        val fuel = values.chemical(3)
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(5), limits.energyCapacity),
            chemicals = listOf(MachineChemicalState("fuel", ResourceLocation.of("mekanism:gas"), fuel?.id, fuel?.amount ?: 0, limits.fuelCapacity)),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL,
            access = values.access(0), redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            energyInputPerTick = values.energyWide(4), maxEnergyOutputPerTick = values.energyWide(7), energyProductionPerTick = production,
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2)))
    }
}
