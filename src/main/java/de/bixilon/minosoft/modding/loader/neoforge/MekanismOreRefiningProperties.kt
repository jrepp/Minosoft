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

/** Pinned refining tracker families normalize here, including mutually exclusive merged stores. */
internal class MekanismOreRefiningProperties(private val process: Process,registries: Map<String,Map<Int,ResourceLocation>>) : MekanismMachineProperties {
    enum class Process { DISSOLUTION, WASHING, CRYSTALLIZING }
    private val merged="mekanism:chemical" in registries
    private val families=if(merged) listOf("mekanism:chemical") else listOf("mekanism:gas","mekanism:infuse_type","mekanism:pigment","mekanism:slurry")
    private val resources=if(merged) when(process) {
        Process.DISSOLUTION -> listOf(Kind.CHEMICAL,Kind.CHEMICAL)
        Process.WASHING -> listOf(Kind.CHEMICAL,Kind.CHEMICAL,Kind.FLUID)
        Process.CRYSTALLIZING -> listOf(Kind.CHEMICAL)
    } else when(process) {
        Process.DISSOLUTION -> listOf(Kind.GAS,Kind.GAS,Kind.INFUSION,Kind.PIGMENT,Kind.SLURRY)
        Process.WASHING -> listOf(Kind.SLURRY,Kind.SLURRY,Kind.FLUID)
        Process.CRYSTALLIZING -> listOf(Kind.GAS,Kind.INFUSION,Kind.PIGMENT,Kind.SLURRY)
    }
    private val errors=if(process==Process.CRYSTALLIZING) listOf("not_enough_energy","not_enough_input","not_enough_output_space","input_does_not_produce_output")
        else listOf("not_enough_energy","not_enough_energy_reduced_rate","not_enough_input","not_enough_secondary_input","not_enough_output_space","input_does_not_produce_output")
    private val energyIndex=3+resources.size
    private val extraIndex=energyIndex+4+errors.size
    private val state=MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE)+resources+List(4){Kind.ENERGY}+List(errors.size){Kind.FLAG}+
        if(process==Process.WASHING)listOf(Kind.ENERGY) else List(2){Kind.INTEGER},
        gasRegistry=registries.getValue(families[0]),infusionRegistry=registries[families.getOrNull(1)].orEmpty(),pigmentRegistry=registries[families.getOrNull(2)].orEmpty(),slurryRegistry=registries[families.getOrNull(3)].orEmpty(),
        fluidRegistry=registries.getValue("minecraft:fluid"),gasCapacity=10000L,infusionCapacity=10000L,pigmentCapacity=10000L,slurryCapacity=10000L)
    override fun trackUpgrades(definition: MekanismUpgradeDefinition)=state.trackUpgrades(definition)
    override fun trackEjection(definition: MekanismEjectionDefinition)=state.trackEjection(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) {revision,values ->
        require(values.number(1) in 0L..2L && values.number(2) in 0L..3L)
        val properties=linkedMapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),"last_energy_received" to values.energy(energyIndex),"energy_per_tick" to values.energy(energyIndex+2))
        for((index,name) in errors.withIndex())properties[name]=if(values.flag(energyIndex+4+index))1L else 0L
        if(process==Process.WASHING)properties["energy_used"]=values.energy(extraIndex)
        val chemicals=if(process==Process.WASHING) listOf("input_slurry","output_slurry").mapIndexed {index,id -> chemical(values,3+index,id,families.last())}
            else families.mapIndexed {index,domain ->chemical(values,3+index+(if(process==Process.DISSOLUTION)1 else 0),(if(process==Process.DISSOLUTION)"output_" else "input_")+domain.substringAfter(':'),domain)}.also {merged ->
                require(merged.count {it.amount>0L}<=1){"Incompatible chemical families in merged refining store"}
            }.let {merged ->if(process==Process.DISSOLUTION)listOf(chemical(values,3,"input_gas",families[0]))+merged else merged}
        val fluid=if(process==Process.WASHING)values.fluid(5) else null
        MachineScreenSnapshot(revision,energy=MachineGaugeState(values.energyWide(energyIndex+3),values.energyWide(energyIndex+1)),
            progress=if(process==Process.WASHING)null else MachineGaugeState(values.number(extraIndex),values.number(extraIndex+1)),
            energyDecimalPlaces=4,energyUnit=ProcessEnergy.JOULE,energyDomain=EnergyUnits.ELECTRICAL,access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),properties=properties,chemicals=chemicals,
            tanks=if(process==Process.WASHING)listOf(MachineTankState("input",fluid?.id,fluid?.amount ?: 0L,10000L)) else emptyList())
    }
    private fun chemical(values: MekanismMachinePropertyState.Values,index: Int,id: String,domain: String): MachineChemicalState {
        val resource=values.chemical(index)
        return MachineChemicalState(id,ResourceLocation.of(domain),resource?.id,resource?.amount ?: 0L,10000L)
    }
}
