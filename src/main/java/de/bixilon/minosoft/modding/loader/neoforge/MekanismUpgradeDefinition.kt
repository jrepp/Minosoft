/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineUpgradeEntry
import de.bixilon.minosoft.data.container.machine.MachineUpgradesState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Source enum numbers and supported sets come from the pinned original component constructors. */
internal class MekanismUpgradeDefinition private constructor(val entries: List<Entry>) {
    data class Entry(val id: ResourceLocation, val ordinal: Int, val maximum: Int)

    fun build(start: Int, values: MekanismMachinePropertyState.Values): MachineUpgradesState = MachineUpgradesState(
        entries.mapIndexed { index, entry -> MachineUpgradeEntry(entry.id, Math.toIntExact(values.number(start + 1 + index)), entry.maximum) },
        MachineGaugeState(values.number(start), 20L))

    fun validate(start: Int, values: Map<Int, MekanismMachinePropertyState.Value>) {
        (values[start] as? MekanismMachinePropertyState.Value.Integer)?.let { require(it.value in 0..20) { "Invalid upgrade installation progress." } }
        entries.forEachIndexed { index, entry ->
            (values[start + 1 + index] as? MekanismMachinePropertyState.Value.Integer)?.let {
                require(it.value in 0..entry.maximum) { "Invalid installed upgrade count." }
            }
        }
    }

    companion object {
        private val SPEED = Entry(ResourceLocation.of("mekanism:speed"), 0, 8)
        private val ENERGY = Entry(ResourceLocation.of("mekanism:energy"), 1, 8)
        private val FILTER = Entry(ResourceLocation.of("mekanism:filter"), 2, 1)
        private val GAS = Entry(ResourceLocation.of("mekanism:gas"), 3, 8)
        private val MUFFLING = Entry(ResourceLocation.of("mekanism:muffling"), 4, 1)
        fun forBlock(block: ResourceLocation): MekanismUpgradeDefinition? {
            if (block == NeoForgeMachineAdapter.QIO_DRIVE_ARRAY || block == NeoForgeMachineAdapter.SOLAR_ACTIVATOR || block == NeoForgeMachineAdapter.FUELWOOD_HEATER || block == NeoForgeMachineAdapter.SECURITY_DESK || block !in NeoForgeMachineAdapter.INTERACTIVE_MACHINES || block in NeoForgeMachineAdapter.CUBE_BLOCKS || block in NeoForgeMachineAdapter.FLUID_TANK_BLOCKS || block in NeoForgeMachineAdapter.CHEMICAL_TANK_BLOCKS) return null
            if (block in NeoForgeMachineAdapter.QIO_TRANSFER_MENUS) return MekanismUpgradeDefinition(listOf(SPEED))
            if (block.namespace == "mekanismgenerators" || block == NeoForgeMachineAdapter.RESISTIVE_HEATER) return MekanismUpgradeDefinition(listOf(MUFFLING))
            if (block == NeoForgeMachineAdapter.PLENISHER) return MekanismUpgradeDefinition(listOf(SPEED, ENERGY))
            if (block == NeoForgeMachineAdapter.PUMP) return MekanismUpgradeDefinition(listOf(SPEED, ENERGY, FILTER))
            val gas = block.path in setOf("purification_chamber", "chemical_injection_chamber", "chemical_dissolution_chamber") ||
                MekanismFactoryDefinition.DEFINITIONS[block]?.type in setOf("purifying", "injecting")
            return MekanismUpgradeDefinition(listOf(SPEED, ENERGY) + (if (gas) listOf(GAS) else emptyList()) + MUFFLING)
        }
    }
}
