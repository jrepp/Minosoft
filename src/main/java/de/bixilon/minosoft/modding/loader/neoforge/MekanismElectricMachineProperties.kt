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

/** Exact TileEntityProgressMachine hierarchy, including the sawmill secondary-output error. */
internal class MekanismElectricMachineProperties(secondaryOutput: Boolean = false, secondaryInput: Boolean = false) : MekanismMachineProperties {
    private val errors = listOf("not_enough_energy", "not_enough_input") +
        (if (secondaryInput) listOf("not_enough_secondary_input") else emptyList()) + "not_enough_output_space" +
        (if (secondaryOutput) listOf("not_enough_secondary_output_space") else emptyList()) + "input_does_not_produce_output"
    private val progressIndex = 7 + errors.size
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE) +
        List(4) { Kind.ENERGY } + List(errors.size) { Kind.FLAG } + List(2) { Kind.INTEGER })

    override fun trackEjection(definition: MekanismEjectionDefinition): Boolean = state.trackEjection(definition)

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3) { "Invalid security/redstone mode." }
        val properties = linkedMapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2),
            "last_energy_received" to values.energy(3), "energy_per_tick" to values.energy(5))
        for ((offset, name) in errors.withIndex()) properties[name] = if (values.flag(7 + offset)) 1L else 0L
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(6), values.energyWide(4)),
            progress = MachineGaugeState(values.number(progressIndex), values.number(progressIndex + 1)), properties = properties,
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL, access = values.access(0), redstoneMode = MekanismRedstoneControl.mode(values.number(2)))
    }
}
