/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.container.machine.MachineTankState
import de.bixilon.minosoft.data.container.machine.MachineThermalState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Exact base fluid, heat-capacitor and energy trackers, followed by production and heat losses. */
internal class MekanismHeatProperties(private val limits: MekanismHeatConfigurations.Limits, fluids: Map<Int,ResourceLocation>) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE, Kind.FLUID,
        Kind.REAL, Kind.REAL, Kind.ENERGY, Kind.ENERGY, Kind.ENERGY, Kind.REAL, Kind.REAL), fluidRegistry = fluids)

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2)
        val heat = values.real(4)
        val capacity = values.real(5)
        require(heat >= 0.0 && capacity >= 1.0) { "Invalid heat capacitor." }
        val fluid = values.fluid(3)
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(7), limits.energyCapacity),
            tanks = listOf(MachineTankState("fuel", fluid?.id, fluid?.amount ?: 0L, limits.lavaCapacity)),
            thermal = MachineThermalState(heat/capacity, values.real(9), values.real(10)),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL, access = values.access(0),
            redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2)),
            energyProductionPerTick = values.energyWide(8), maxEnergyOutputPerTick = limits.maxOutput)
    }
}
