/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineChemicalState
import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineProcessState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Original parallel progress/error arrays normalize atomically into independent native operations. */
internal class MekanismFactoryProperties(private val definition: MekanismFactoryDefinition, registry: Map<Int, ResourceLocation> = emptyMap()) : MekanismMachineProperties {
    private val energyStart = if (definition.chemical) 4 else 3
    private val progressStart = energyStart + 4
    private val errorStart = progressStart + definition.processes
    private val usageIndex = errorStart + definition.processes * definition.errors.size
    private val capacity = (if (definition.gas) 210L else 1000L) * definition.processes
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.REDSTONE) +
        (if (definition.chemical) listOf(if (definition.gas) Kind.GAS else Kind.INFUSION) else emptyList()) +
        List(4) { Kind.ENERGY } + List(definition.processes) { Kind.INTEGER } +
        List(definition.processes * definition.errors.size) { Kind.FLAG } + listOf(Kind.ENERGY, Kind.FLAG, Kind.INTEGER),
        gasRegistry = if (definition.gas) registry else emptyMap(), infusionRegistry = if (definition.infusion) registry else emptyMap(),
        gasCapacity = if (definition.gas) capacity else 0, infusionCapacity = if (definition.infusion) capacity else 1000)

    override fun trackEjection(definition: MekanismEjectionDefinition): Boolean = state.trackEjection(definition)

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3) { "Invalid factory security/redstone mode." }
        val ticks = values.number(usageIndex + 2)
        val processes = List(definition.processes) { index ->
            val issues = definition.errors.filterIndexed { offset, _ -> values.flag(errorStart + index * definition.errors.size + offset) }.toSet()
            MachineProcessState("process_$index", MachineGaugeState(values.number(progressStart + index), ticks), issues)
        }
        val chemicals = if (definition.chemical) {
            val chemical = values.chemical(3)
            listOf(MachineChemicalState(if (definition.gas) "gas" else "infusion",
                ResourceLocation.of(if (definition.gas) "mekanism:gas" else "mekanism:infuse_type"), chemical?.id, chemical?.amount ?: 0L, capacity))
        } else emptyList()
        MachineScreenSnapshot(revision, energy = MachineGaugeState(values.energyWide(energyStart + 3), values.energyWide(energyStart + 1)),
            processes = processes, chemicals = chemicals, sortingEnabled = values.flag(usageIndex + 1),
            properties = mapOf("security_mode" to values.number(1), "redstone_mode" to values.number(2)),
            energyInputPerTick = values.energyWide(energyStart), energyConsumptionPerTick = values.energyWide(usageIndex),
            energyDecimalPlaces = 4, energyUnit = ProcessEnergy.JOULE, energyDomain = EnergyUnits.ELECTRICAL,
            access = values.access(0), redstoneMode = MekanismRedstoneControl.mode(values.number(2)))
    }
}
