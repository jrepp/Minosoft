/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** No upgrade slots or machine-rate trackers: security, redstone, input and stored energy only. */
internal class MekanismEnergyCubeProperties(private val tier: MekanismEnergyCubeConfigurations.Tier) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE, Kind.ENERGY, Kind.ENERGY))

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3)
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(4), tier.capacity),
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2)),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL, access = values.access(0), redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            energyInputPerTick = values.energyWide(3), maxEnergyOutputPerTick = tier.output)
    }
}
