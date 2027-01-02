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
import de.bixilon.minosoft.data.container.machine.MachineTankState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Exact Separator: two gas tanks, fluid input, energy, six errors and two dump modes. */
internal class MekanismSeparatorProperties(gases: Map<Int,ResourceLocation>, fluids: Map<Int,ResourceLocation>) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE,Kind.GAS,Kind.GAS,Kind.FLUID)+
        List(4) { Kind.ENERGY }+List(6) { Kind.FLAG }+List(2) { Kind.INTEGER }+Kind.ENERGY,
        gasRegistry=gases,gasCapacity=2400L,fluidRegistry=fluids)

    override fun trackEjection(definition: MekanismEjectionDefinition): Boolean = state.trackEjection(definition)

    override fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = state.trackUpgrades(definition)

    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision,values ->
        require(values.number(1) in 0..2 && values.number(2) in 0..3)
        require(values.number(16) in 0..2 && values.number(17) in 0..2) { "Invalid Separator dumping mode." }
        val properties=linkedMapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),
            "last_energy_received" to values.energy(6),"energy_per_tick" to values.energy(8),
            "left_dump_mode" to values.number(16),"right_dump_mode" to values.number(17),"energy_used" to values.energy(18))
        val errors=listOf("not_enough_energy","not_enough_energy_reduced_rate","not_enough_input",
            "not_enough_left_output_space","not_enough_right_output_space","input_does_not_produce_output")
        for((index,name) in errors.withIndex()) properties[name]=if(values.flag(10+index)) 1L else 0L
        val fluid=values.fluid(5)
        MachineScreenSnapshot(revision,energy=MachineGaugeState(values.energyWide(9),values.energyWide(7)),
            energyDecimalPlaces=4,energyUnit=ProcessEnergy.JOULE,energyDomain=EnergyUnits.ELECTRICAL,
            access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),properties=properties,
            tanks=listOf(MachineTankState("input",fluid?.id,fluid?.amount ?: 0L,24000L)),
            chemicals=listOf("left_output","right_output").mapIndexed { index,id ->
                val gas=values.chemical(3+index)
                MachineChemicalState(id,ResourceLocation.of("mekanism:gas"),gas?.id,gas?.amount ?: 0L,2400L)
            })
    }
}
