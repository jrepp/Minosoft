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

/** Exact Solar Generator tracker schema; capacity comes from the synchronized server config. */
internal class MekanismSolarProperties(private val capacity: java.math.BigInteger) : MekanismMachineProperties {
    constructor(capacity: Long) : this(java.math.BigInteger.valueOf(capacity))
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE,
        Kind.ENERGY, Kind.ENERGY, Kind.FLAG, Kind.ENERGY, Kind.ENERGY))

    init { require(capacity.signum() > 0 && capacity <= java.math.BigInteger("184467440737095516159999")) }

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3) { "Invalid security/redstone mode." }
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(4), capacity),
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2),
                "sees_sun" to if (values.flag(5)) 1L else 0L),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL, access = values.access(0), redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            energyInputPerTick = values.energyWide(3), energyProductionPerTick = values.energyWide(7), maxEnergyOutputPerTick = values.energyWide(6))
    }
}
