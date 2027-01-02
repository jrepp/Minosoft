/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Source frequency serializers and authorization stay behind the open menu's generation owner. */
internal class MekanismFrequencyCommands(private val valid: (MachineContainer)->Boolean,private val gate: QuiescentCallback<Unit>) : MachineFrequencyControl {
    override val maximumNameLength=16
    override fun acceptsName(name: String)=name.length in 1..maximumNameLength && name.all {it.isLetterOrDigit() || it in "- |'\"_+:()?!/@\$`~,.#"}
    private fun state(container: MachineContainer)=container.machineState.snapshot.frequency?.takeIf {valid(container) && container.type.identifier in NeoForgeMachineAdapter.QIO_FREQUENCY_MENUS}
    private fun send(container: MachineContainer,identity: MachineFrequencyIdentity,set: Boolean): Boolean {
        container.session.connection.send(ChannelC2SP(TILE,encodeTile(container.session,requireNotNull(container.position),identity,set),rawData=true));return true
    }
    override fun setName(container: MachineContainer,name: String,mode: MachineAccessMode): Boolean = gate.invoke {
        if(state(container)==null || !acceptsName(name))false else send(container,MachineFrequencyIdentity(name,mode,container.session.player.uuid),true)
    } ?: false
    override fun select(container: MachineContainer,identity: MachineFrequencyIdentity): Boolean = gate.invoke {
        val state=state(container) ?: return@invoke false
        if(state.selected?.identity==identity || state.options(identity.mode).none {it.identity==identity})false else send(container,identity,true)
    } ?: false
    override fun remove(container: MachineContainer,identity: MachineFrequencyIdentity): Boolean = gate.invoke {
        val state=state(container) ?: return@invoke false
        if(identity.owner!=container.session.player.uuid || !state.contains(identity))false else send(container,identity,false)
    } ?: false
    override fun cycleColor(container: MachineContainer,reverse: Boolean): Boolean = gate.invoke {
        val selected=state(container)?.selected ?: return@invoke false
        if(selected.identity.owner!=container.session.player.uuid || selected.color==null)return@invoke false
        container.session.connection.send(ChannelC2SP(COLOR,encodeColor(container.session,selected.identity,!reverse),rawData=true));true
    } ?: false
    companion object {
        val TILE=ResourceLocation.of("mekanism:set_tile_frequency")
        val COLOR=ResourceLocation.of("mekanism:set_frequency_color")
        private fun PlayOutByteBuffer.identity(identity: MachineFrequencyIdentity) {
            require(identity.name.length in 1..16);writeString("QIO");writeString(identity.name)
            writeVarInt(when(identity.mode){MachineAccessMode.PUBLIC ->0;MachineAccessMode.PRIVATE ->1;MachineAccessMode.TRUSTED ->2})
            writeBoolean(identity.owner!=null);identity.owner?.let(::writeUUID)
        }
        fun encodeTile(session: PlaySession,position: BlockPosition,identity: MachineFrequencyIdentity,set: Boolean)=PlayOutByteBuffer(session).apply {NeoForgeRelease.requireSupported(session.version.name);writeBoolean(set);identity(identity);writeBlockPosition(position)}.toArray()
        fun encodeColor(session: PlaySession,identity: MachineFrequencyIdentity,next: Boolean)=PlayOutByteBuffer(session).apply {NeoForgeRelease.requireSupported(session.version.name);writeBoolean(next);identity(identity)}.toArray()
    }
}
