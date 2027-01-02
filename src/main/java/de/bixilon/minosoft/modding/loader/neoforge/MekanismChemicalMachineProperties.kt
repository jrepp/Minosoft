/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineChemicalState
import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Pinned Infuser/AdvancedElectricMachine: one chemical before energy, five errors, then progress. */
internal class MekanismChemicalMachineProperties(registry: Map<Int,ResourceLocation>, private val gas: Boolean = false) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE,if (gas) Kind.GAS else Kind.INFUSION)+
        List(4) { Kind.ENERGY }+List(5) { Kind.FLAG }+List(2) { Kind.INTEGER },infusionRegistry=if (gas) emptyMap() else registry,gasRegistry=if (gas) registry else emptyMap(),gasCapacity=if (gas) 210L else 0L)

    override fun trackEjection(definition: MekanismEjectionDefinition): Boolean = state.trackEjection(definition)

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision,values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3)
        val properties=linkedMapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),
            "last_energy_received" to values.energy(4),"energy_per_tick" to values.energy(6))
        val errors=listOf("not_enough_energy","not_enough_input","not_enough_secondary_input","not_enough_output_space","input_does_not_produce_output")
        for((index,name) in errors.withIndex()) properties[name]=if(values.flag(8+index)) 1L else 0L
        val chemical=values.chemical(3)
        MachineScreenSnapshot(revision,energy=MachineGaugeState(values.energyWide(7),values.energyWide(5)),
            progress=MachineGaugeState(values.number(13),values.number(14)),properties=properties,
            energyDecimalPlaces=4,energyUnit=ProcessEnergy.JOULE,energyDomain=EnergyUnits.ELECTRICAL,access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),
            chemicals=listOf(MachineChemicalState(if (gas) "gas" else "infusion",ResourceLocation.of(if (gas) "mekanism:gas" else "mekanism:infuse_type"),chemical?.id,chemical?.amount ?: 0L,if (gas) 210L else 1000L)))
    }
}
