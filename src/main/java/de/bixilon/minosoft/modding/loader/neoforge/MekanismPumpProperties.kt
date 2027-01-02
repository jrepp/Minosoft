/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineResourceTarget
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.container.machine.MachineTankState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy
import java.math.BigInteger

/** Exact original ten-tracker pump schema; active type is a selection, never another storage tank. */
internal class MekanismPumpProperties(fluids: Map<Int, ResourceLocation>) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE,
        Kind.FLUID, Kind.ENERGY, Kind.ENERGY, Kind.ENERGY, Kind.ENERGY, Kind.FLAG, Kind.FLUID), fluidRegistry = fluids)
    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3)
        val fluid = values.fluid(3)
        val running = values.flag(8)
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(7), values.energyWide(5)),
            tanks = listOf(MachineTankState("output", fluid?.id, fluid?.amount ?: 0L, 10000L)),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL,
            energyInputPerTick = values.energyWide(4), energyConsumptionPerTick = if (running) values.energyWide(6) else BigInteger.ZERO,
            access = values.access(0), redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            resourceTarget = MachineResourceTarget(MekanismMaterialPorts.FLUID, values.fluid(9)?.id), operating = running,
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2)))
    }
}
