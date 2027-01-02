/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineChemicalState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Eight original chemical/access/error trackers plus independently replicated block activity; no electrical or upgrade state. */
internal class MekanismSolarActivationProperties(gases: Map<Int,ResourceLocation>, private val active: () -> Boolean) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE,Kind.GAS,Kind.GAS,Kind.FLAG,Kind.FLAG,Kind.FLAG),gasRegistry=gases,gasCapacity=10000L)
    private var lastActive: Boolean? = null
    override fun trackEjection(definition: MekanismEjectionDefinition): Boolean = state.trackEjection(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer,::build)
    override fun refresh(): MachineScreenSnapshot? = if(lastActive == active()) null else state.refresh(::build)
    private fun build(revision: Long,values: MekanismMachinePropertyState.Values): MachineScreenSnapshot {
        require(values.number(1) in 0L..2L && values.number(2) in 0L..3L)
        val running=active()
        return MachineScreenSnapshot(revision,access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(2)),operating=running,
            chemicals=listOf("input","output").mapIndexed { index,name -> val gas=values.chemical(3+index);MachineChemicalState(name,MekanismMaterialPorts.GAS,gas?.id,gas?.amount ?: 0L,10000L) },
            properties=mapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),"not_enough_input" to if(values.flag(5))1L else 0L,
                "not_enough_output_space" to if(values.flag(6))1L else 0L,"input_does_not_produce_output" to if(values.flag(7))1L else 0L)).also {lastActive=running}
    }
}
