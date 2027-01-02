/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineEnergyDemandState
import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.container.machine.MachineThermalState
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Separate original fuel and electric heaters; neither has configurable resource sides. */
internal class MekanismHeaterProperties(private val electric: Boolean) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(if (electric)
        listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE, Kind.REAL, Kind.REAL, Kind.ENERGY, Kind.ENERGY, Kind.ENERGY, Kind.ENERGY, Kind.REAL, Kind.REAL, Kind.ENERGY)
        else listOf(Kind.ACCESS, Kind.INTEGER, Kind.REAL, Kind.REAL, Kind.INTEGER, Kind.INTEGER, Kind.REAL, Kind.REAL))
    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = electric && state.trackUpgrades(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2)
        val heatIndex = if (electric) 3 else 2
        val heat = values.real(heatIndex)
        val heatCapacity = values.real(heatIndex + 1)
        require(heat >= 0.0 && heatCapacity >= 1.0) { "Invalid heater heat capacitor." }
        if (electric) require(values.energyWide(6) == values.energyWide(7).multiply(java.math.BigInteger.valueOf(400)).min(MekanismEnergyDemandControl.MAXIMUM)) { "Heater capacity does not match original demand storage." }
        val lossIndex = if (electric) 9 else 6
        val snapshot = MachineScreenSnapshot(revision, access = values.access(0),
            properties = mapOf("security_mode" to values.number(1)),
            thermal = MachineThermalState(heat / heatCapacity, values.real(lossIndex), values.real(lossIndex + 1)))
        if (electric) snapshot.copy(
            energy = MachineGaugeState(values.energyWide(8), values.energyWide(6)),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL,
            energyConsumptionPerTick = values.energyWide(11), redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            energyDemand = MachineEnergyDemandState(values.energyWide(7), MekanismEnergyDemandControl.MAXIMUM))
        else snapshot.copy(fuel = MachineGaugeState(values.number(4), values.number(5)))
    }
}
