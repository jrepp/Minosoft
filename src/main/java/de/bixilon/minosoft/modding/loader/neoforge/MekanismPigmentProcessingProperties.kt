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
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Original pigment tracker layouts normalize into the existing chemical and machine services. */
internal class MekanismPigmentProcessingProperties(pigments: Map<Int,ResourceLocation>,private val process: Process) : MekanismMachineProperties {
    enum class Process { EXTRACTING, MIXING, PAINTING }
    private val mixing=process==Process.MIXING
    private val tanks=if(mixing)listOf("left_input","right_input","output") else listOf(if(process==Process.EXTRACTING)"output" else "input")
    private val capacities=when(process){Process.EXTRACTING->listOf(20000L);Process.MIXING->listOf(1000L,1000L,2000L);Process.PAINTING->listOf(15000L)}
    private val errors=when(process){
        Process.EXTRACTING->listOf("not_enough_energy","not_enough_input","not_enough_output_space","input_does_not_produce_output")
        Process.MIXING->listOf("not_enough_energy","not_enough_energy_reduced_rate","not_enough_left_input","not_enough_right_input","not_enough_output_space","input_does_not_produce_output")
        Process.PAINTING->listOf("not_enough_energy","not_enough_input","not_enough_secondary_input","not_enough_output_space","input_does_not_produce_output")
    }
    private val energyIndex=3+tanks.size
    private val extraIndex=energyIndex+4+errors.size
    private val state=MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE)+List(tanks.size){Kind.PIGMENT}+List(4){Kind.ENERGY}+List(errors.size){Kind.FLAG}+
        if(mixing)listOf(Kind.ENERGY) else List(2){Kind.INTEGER},pigmentRegistry=pigments,pigmentCapacity=capacities.max())
    override fun trackUpgrades(definition: MekanismUpgradeDefinition)=state.trackUpgrades(definition)
    override fun trackEjection(definition: MekanismEjectionDefinition)=state.trackEjection(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer){revision,values ->
        require(values.number(1) in 0L..2L && values.number(2) in 0L..3L)
        val properties=linkedMapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),"last_energy_received" to values.energy(energyIndex),"energy_per_tick" to values.energy(energyIndex+2))
        for((index,name) in errors.withIndex())properties[name]=if(values.flag(energyIndex+4+index))1L else 0L
        if(mixing)properties["energy_used"]=values.energy(extraIndex)
        MachineScreenSnapshot(revision,energy=MachineGaugeState(values.energyWide(energyIndex+3),values.energyWide(energyIndex+1)),
            progress=if(mixing)null else MachineGaugeState(values.number(extraIndex),values.number(extraIndex+1)),
            energyConsumptionPerTick=if(mixing)values.energyWide(extraIndex) else null,
            energyDecimalPlaces=4,energyUnit=ProcessEnergy.JOULE,energyDomain=EnergyUnits.ELECTRICAL,
            access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),properties=properties,
            chemicals=tanks.mapIndexed {index,id -> val pigment=values.chemical(3+index);MachineChemicalState(id,MekanismMaterialPorts.PIGMENT,pigment?.id,pigment?.amount ?: 0L,capacities[index])})
    }
}
