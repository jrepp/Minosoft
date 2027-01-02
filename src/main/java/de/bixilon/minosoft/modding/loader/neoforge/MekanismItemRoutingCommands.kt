/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Source filter serializers and indexed commands stay inside the matching open-menu owner. */
internal class MekanismItemRoutingCommands(private val valid: (MachineContainer)->Boolean,private val gate: QuiescentCallback<Unit>) : MachineItemRoutingControl {
    private fun state(container: MachineContainer)=container.machineState.snapshot.itemRouting?.takeIf {valid(container) && container.type.identifier in NeoForgeMachineAdapter.QIO_TRANSFER_MENUS}
    override fun acceptsPattern(kind: MachineItemRule.Pattern.Kind,value: String)=MekanismQIOFilterCodec.accepts(kind,value)
    override fun fromStack(container: MachineContainer,stack: ItemStack,fuzzy: Boolean)=MachineItemRule.Item(stack.item.identifier,ImmutableNbtCompound(stack.toNbt(container.session.version,container.session.registries)),fuzzy)
    private fun request(container: MachineContainer,channel: String,body: PlayOutByteBuffer.()->Unit): Boolean {
        val buffer=PlayOutByteBuffer(container.session);NeoForgeRelease.requireSupported(container.session.version.name);buffer.body();val bytes=buffer.toArray();require(bytes.size<=1048576)
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:$channel"),bytes,rawData=true));return true
    }
    override fun add(container: MachineContainer,filter: MachineItemFilter): Boolean=gate.invoke {
        val state=state(container) ?: return@invoke false
        if(state.filters.size>=256 || filter in state.filters)return@invoke false
        request(container,"new_filter"){writeBlockPosition(requireNotNull(container.position));MekanismQIOFilterCodec.write(this,filter)}
    } ?: false
    override fun edit(container: MachineContainer,index: Int,expected: MachineItemFilter,replacement: MachineItemFilter?): Boolean=gate.invoke {
        val state=state(container) ?: return@invoke false
        if(state.filters.getOrNull(index)!=expected || replacement==expected || replacement!=null && state.filters.any {it==replacement})return@invoke false
        val sameKind=replacement==null || when(val original=expected.rule) {is MachineItemRule.Item ->replacement.rule is MachineItemRule.Item;is MachineItemRule.Pattern ->(replacement.rule as? MachineItemRule.Pattern)?.kind==original.kind}
        if(!sameKind)return@invoke false
        request(container,"edit_filter") {writeBlockPosition(requireNotNull(container.position));MekanismQIOFilterCodec.write(this,expected);writeBoolean(replacement!=null);replacement?.let {MekanismQIOFilterCodec.write(this,it)}}
    } ?: false
    override fun move(container: MachineContainer,index: Int,expected: MachineItemFilter,direction: MachineItemRoutingControl.Move): Boolean=gate.invoke {
        val state=state(container) ?: return@invoke false
        if(state.filters.getOrNull(index)!=expected || index==0 && direction in setOf(MachineItemRoutingControl.Move.UP,MachineItemRoutingControl.Move.FIRST) || index==state.filters.lastIndex && direction in setOf(MachineItemRoutingControl.Move.DOWN,MachineItemRoutingControl.Move.LAST))return@invoke false
        val code=when(direction){MachineItemRoutingControl.Move.UP ->23;MachineItemRoutingControl.Move.DOWN ->24;MachineItemRoutingControl.Move.FIRST ->25;MachineItemRoutingControl.Move.LAST ->26}
        command(container,code,index)
    } ?: false
    private fun command(container: MachineContainer,code: Int,index: Int=0)=request(container,"gui_interact"){writeVarInt(2);writeVarInt(code);writeBlockPosition(requireNotNull(container.position));writeVarInt(index)}
    override fun toggleUnfiltered(container: MachineContainer): Boolean=gate.invoke {if(state(container)==null)false else command(container,if(container.type.identifier==NeoForgeMachineAdapter.QIO_IMPORTER)6 else 7)} ?: false
    override fun toggleRoundRobin(container: MachineContainer): Boolean=gate.invoke {if(state(container)?.roundRobin==null)false else command(container,44)} ?: false
}
