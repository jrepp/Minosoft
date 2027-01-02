/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.container.machine.MachineTankState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.processing.ProcessEnergy

/** Original food processor tracker order; food-dependent recipe execution remains on its authority. */
internal class MekanismLiquifierProperties(fluids: Map<Int,ResourceLocation>, remainder: Boolean = false) : MekanismMachineProperties {
    private val errors=listOfNotNull("not_enough_energy","not_enough_input","not_enough_output_space",if(remainder) "not_enough_item_output_space" else null,"input_does_not_produce_output")
    private val state=MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE,Kind.FLUID)+List(4){Kind.ENERGY}+List(errors.size){Kind.FLAG}+List(2){Kind.INTEGER},fluidRegistry=fluids)
    override fun trackUpgrades(definition: MekanismUpgradeDefinition)=state.trackUpgrades(definition)
    override fun trackEjection(definition: MekanismEjectionDefinition)=state.trackEjection(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer){revision,values ->
        require(values.number(1) in 0L..2L && values.number(2) in 0L..3L)
        val properties=linkedMapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),"last_energy_received" to values.energy(4),"energy_per_tick" to values.energy(6))
        for((index,name) in errors.withIndex())properties[name]=if(values.flag(8+index))1L else 0L
        val fluid=values.fluid(3)
        MachineScreenSnapshot(revision,energy=MachineGaugeState(values.energyWide(7),values.energyWide(5)),progress=MachineGaugeState(values.number(8+errors.size),values.number(9+errors.size)),
            energyDecimalPlaces=4,energyUnit=ProcessEnergy.JOULE,energyDomain=EnergyUnits.ELECTRICAL,access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),properties=properties,
            tanks=listOf(MachineTankState("output",fluid?.id,fluid?.amount ?: 0L,10000L)))
    }
}
