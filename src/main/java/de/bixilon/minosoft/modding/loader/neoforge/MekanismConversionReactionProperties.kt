/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineChemicalState
import de.bixilon.minosoft.data.container.machine.MachineConversionDirection
import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.container.machine.MachineTankState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Exact Rotary/PRC tracker layouts; variable source rates and durations remain authoritative. */
internal class MekanismConversionReactionProperties(gases: Map<Int,ResourceLocation>,fluids: Map<Int,ResourceLocation>,private val rotary: Boolean) : MekanismMachineProperties {
    private val errors=if(rotary)listOf("not_enough_energy","not_enough_energy_reduced_rate","not_enough_fluid_input","not_enough_gas_input","not_enough_gas_output_space","not_enough_fluid_output_space","input_does_not_produce_output")
        else listOf("not_enough_energy","not_enough_item_input","not_enough_fluid_input","not_enough_gas_input","not_enough_item_output_space","not_enough_gas_output_space","input_does_not_produce_output")
    private val energyIndex=if(rotary)5 else 6
    private val extraIndex=energyIndex+4+errors.size
    private val state=MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE,Kind.GAS)+(if(rotary)emptyList() else listOf(Kind.GAS))+Kind.FLUID+
        List(4){Kind.ENERGY}+List(errors.size){Kind.FLAG}+if(rotary)listOf(Kind.FLAG,Kind.ENERGY) else List(2){Kind.INTEGER},gasRegistry=gases,gasCapacity=10000L,fluidRegistry=fluids)
    override fun trackUpgrades(definition: MekanismUpgradeDefinition)=state.trackUpgrades(definition)
    override fun trackEjection(definition: MekanismEjectionDefinition)=state.trackEjection(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer){revision,values ->
        require(values.number(1) in 0L..2L&&values.number(2) in 0L..3L)
        val properties=linkedMapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),"last_energy_received" to values.energy(energyIndex),"energy_per_tick" to values.energy(energyIndex+2))
        for((index,name) in errors.withIndex())properties[name]=if(values.flag(energyIndex+4+index))1L else 0L
        if(rotary)properties["energy_used"]=values.energy(extraIndex+1)
        val fluid=values.fluid(if(rotary)4 else 5)
        val gases=if(rotary)listOf("conversion") else listOf("input","output")
        MachineScreenSnapshot(revision,energy=MachineGaugeState(values.energyWide(energyIndex+3),values.energyWide(energyIndex+1)),
            energyConsumptionPerTick=if(rotary)values.energyWide(extraIndex+1) else null,energyDecimalPlaces=4,energyUnit=ProcessEnergy.JOULE,energyDomain=EnergyUnits.ELECTRICAL,
            progress=if(rotary)null else MachineGaugeState(values.number(extraIndex),values.number(extraIndex+1)),
            access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),properties=properties,
            tanks=listOf(MachineTankState(if(rotary)"conversion" else "input",fluid?.id,fluid?.amount ?: 0L,10000L)),
            chemicals=gases.mapIndexed {index,id ->val gas=values.chemical(3+index);MachineChemicalState(id,ResourceLocation.of("mekanism:gas"),gas?.id,gas?.amount ?: 0L,10000L)},
            conversionDirection=if(!rotary)null else if(values.flag(extraIndex))MachineConversionDirection.FLUID_TO_CHEMICAL else MachineConversionDirection.CHEMICAL_TO_FLUID)
    }
}
