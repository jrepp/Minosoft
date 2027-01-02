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
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy
import java.math.BigInteger

/** Six base trackers plus the independently replicated active block state; no source execution crosses this edge. */
internal class MekanismBioGeneratorProperties(private val limits: MekanismBioGeneratorConfigurations.Limits,
    fluids: Map<Int, ResourceLocation>, private val active: () -> Boolean) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE, Kind.FLUID, Kind.ENERGY, Kind.ENERGY), fluidRegistry = fluids)
    private var lastActive: Boolean? = null
    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer, ::build)
    override fun refresh(): MachineScreenSnapshot? = if (lastActive == active()) null else state.refresh(::build)
    private fun build(revision: Long, values: MekanismMachinePropertyState.Values): MachineScreenSnapshot {
        require(values.number(1) in 0..2 && values.number(2) in 0..3)
        val running = active()
        val fuel = values.fluid(3)
        return MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(5), limits.energyCapacity),
            tanks = listOf(MachineTankState("fuel", fuel?.id, fuel?.amount ?: 0, limits.fuelCapacity)),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL,
            access = values.access(0), redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            energyInputPerTick = values.energyWide(4), energyProductionPerTick = if (running) limits.generation else BigInteger.ZERO,
            maxEnergyOutputPerTick = limits.generation.multiply(BigInteger.TWO).min(MAX_ENERGY),
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2)))
            .also { lastActive = running }
    }
    private companion object { val MAX_ENERGY = BigInteger("184467440737095516159999") }
}
