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

/** Seven source trackers: shared base, dimensionless wind multiplier and dimension blacklist flag. */
internal class MekanismWindProperties(private val limits: MekanismWindConfigurations.Limits) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE,
        Kind.ENERGY, Kind.ENERGY, Kind.FIXED_DECIMAL, Kind.FLAG))

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3)
        val blacklisted = values.flag(6)
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(4), limits.capacity),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL, access = values.access(0),
            redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2),
                "dimension_blacklisted" to if (blacklisted) 1L else 0L),
            energyInputPerTick = values.energyWide(3), maxEnergyOutputPerTick = limits.maxOutput,
            energyPotentialPerTick = if (blacklisted) java.math.BigInteger.ZERO else limits.potential(values.fixedDecimal(5)))
    }
}
