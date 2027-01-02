/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineAccessMode
import de.bixilon.minosoft.data.container.machine.MachineAccessPolicyControl
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Exact source policy commands live behind the existing menu generation's request owner. */
internal class MekanismAccessPolicyCommands(private val valid: (MachineContainer)->Boolean,private val gate: QuiescentCallback<Unit>) : MachineAccessPolicyControl {
    override val maximumNameLength = 16
    override fun acceptsName(name: String) = name.length in 1..maximumNameLength && name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' }
    private fun owner(container: MachineContainer) = valid(container) && container.type.identifier == NeoForgeMachineAdapter.SECURITY_DESK && container.machineState.snapshot.access?.canConfigure(container.session.player.uuid) == true
    private fun command(container: MachineContainer,code: Int,value: Int): Boolean {
        val bytes=PlayOutByteBuffer(container.session).apply {
            NeoForgeRelease.requireSupported(container.session.version.name)
            writeVarInt(2);writeVarInt(code);writeBlockPosition(requireNotNull(container.position));writeVarInt(value)
        }.toArray()
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"),bytes,rawData=true));return true
    }
    override fun selectMode(container: MachineContainer,mode: MachineAccessMode): Boolean = gate.invoke {
        if(!owner(container) || container.machineState.snapshot.access?.mode == mode) false else command(container,32,when(mode) {MachineAccessMode.PUBLIC -> 0;MachineAccessMode.PRIVATE -> 1;MachineAccessMode.TRUSTED -> 2})
    } ?: false
    override fun toggleOverride(container: MachineContainer): Boolean = gate.invoke { if(!owner(container)) false else command(container,47,0) } ?: false
    override fun addTrusted(container: MachineContainer,name: String): Boolean = gate.invoke {
        if(!owner(container) || !acceptsName(name) || requireNotNull(container.machineState.snapshot.access).trustedPlayers.size >= de.bixilon.minosoft.data.container.machine.MachineAccessState.MAX_TRUSTED_PLAYERS) return@invoke false
        val bytes=PlayOutByteBuffer(container.session).apply {writeBlockPosition(requireNotNull(container.position));writeString(name)}.toArray()
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:add_trusted"),bytes,rawData=true));true
    } ?: false
    override fun removeTrusted(container: MachineContainer,index: Int,expectedName: String): Boolean = gate.invoke {
        if(!owner(container) || expectedName.length > 38 || container.machineState.snapshot.access?.trustedPlayers?.getOrNull(index) != expectedName) false else command(container,48,index)
    } ?: false
}
