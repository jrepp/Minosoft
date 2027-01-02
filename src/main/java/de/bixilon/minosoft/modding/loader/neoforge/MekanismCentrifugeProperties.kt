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

/** Original powered gas conversion reports measured energy use, not a fabricated progress counter. */
internal class MekanismCentrifugeProperties(gases: Map<Int,ResourceLocation>) : MekanismMachineProperties {
    private val errors=listOf("not_enough_energy","not_enough_energy_reduced_rate","not_enough_input","not_enough_output_space","input_does_not_produce_output")
    private val state=MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE,Kind.GAS,Kind.GAS)+List(4){Kind.ENERGY}+List(5){Kind.FLAG}+Kind.ENERGY,gasRegistry=gases,gasCapacity=10000L)
    override fun trackUpgrades(definition: MekanismUpgradeDefinition)=state.trackUpgrades(definition)
    override fun trackEjection(definition: MekanismEjectionDefinition)=state.trackEjection(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision,values ->
        require(values.number(1) in 0L..2L && values.number(2) in 0L..3L)
        val properties=linkedMapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),"last_energy_received" to values.energy(5),"energy_per_tick" to values.energy(7),"energy_used" to values.energy(14))
        for((index,name) in errors.withIndex())properties[name]=if(values.flag(9+index))1L else 0L
        MachineScreenSnapshot(revision,energy=MachineGaugeState(values.energyWide(8),values.energyWide(6)),energyDecimalPlaces=4,energyUnit=ProcessEnergy.JOULE,energyDomain=EnergyUnits.ELECTRICAL,energyConsumptionPerTick=values.energyWide(14),
            access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),properties=properties,
            chemicals=listOf("input","output").mapIndexed { index,name -> val gas=values.chemical(3+index);MachineChemicalState(name,MekanismMaterialPorts.GAS,gas?.id,gas?.amount ?: 0L,10000L) })
    }
}
