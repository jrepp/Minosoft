/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer

/** Source predicate enums, ghost item bytes and wildcard syntax terminate at immutable native rules. */
internal object MekanismQIOFilterCodec {
    /** The item as the server sent it, its data has to be the same to find the filter again. */
    private const val STACK="minosoft:stack"
    fun accepts(kind: MachineItemRule.Pattern.Kind,value: String)=value.length in 1..128 && when(kind) {
        MachineItemRule.Pattern.Kind.TAG ->value.matches(Regex("[a-z0-9_.*?/-]+:[a-z0-9_.*?/-]+"))
        MachineItemRule.Pattern.Kind.NAMESPACE ->value.matches(Regex("[a-z0-9_.*?-]+"))
    }
    private fun flag(buffer: PlayInByteBuffer)=buffer.readUnsignedByte().also {require(it in 0..1)}==1
    private fun text(buffer: PlayInByteBuffer): String {
        val length=buffer.readVarInt();require(length in 1..512 && length<=buffer.size-buffer.offset)
        val decoder=Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        return decoder.decode(java.nio.ByteBuffer.wrap(buffer.readByteArray(length))).toString().also {require(it.length in 1..128)}
    }
    fun read(buffer: PlayInByteBuffer): List<MachineItemFilter> {
        val length=buffer.readVarInt();require(length in 1..1048576 && length<=buffer.size-buffer.offset)
        val reader=PlayInByteBuffer(buffer.readByteArray(length),buffer.session);val count=reader.readVarInt();require(count in 0..256)
        val filters=List(count) {
            val type=reader.readVarInt();require(type in 7..9);val enabled=flag(reader)
            val rule=if(type==7 && Mekanism21.active(reader.session)) {
                val start=reader.offset
                val stack=requireNotNull(reader.readItemStack()) {"An item predicate requires an item."}
                val length=reader.offset-start;reader.offset=start;val raw=reader.readByteArray(length)
                MachineItemRule.Item(stack.item.identifier,ImmutableNbtCompound(mapOf(STACK to raw)),flag(reader))
            } else if(type==7) {
                val fuzzy=flag(reader);require(flag(reader)) {"An item predicate requires an item."}
                val item=requireNotNull(reader.readRegistryItemOrNull(reader.session.registries.item));val amount=reader.readUnsignedByte();require(amount in 1..127)
                val data=BoundedNetworkNbt.read(reader).toJsonObject().orEmpty()
                MachineItemRule.Item(item.identifier,ImmutableNbtCompound(data),fuzzy)
            } else {
                val kind=if(type==8)MachineItemRule.Pattern.Kind.NAMESPACE else MachineItemRule.Pattern.Kind.TAG
                val value=text(reader);require(accepts(kind,value));MachineItemRule.Pattern(kind,value)
            }
            MachineItemFilter(enabled,rule)
        }
        require(reader.offset==reader.size);require(filters.distinct().size==filters.size) {"Duplicate source filters."}
        return java.util.List.copyOf(filters)
    }
    fun write(buffer: PlayOutByteBuffer,filter: MachineItemFilter) {
        NeoForgeRelease.requireSupported(buffer.session.version.name)
        when(val rule=filter.rule) {
            is MachineItemRule.Item -> if(Mekanism21.active(buffer.session)) {
                buffer.writeVarInt(7);buffer.writeBoolean(filter.enabled)
                val raw=rule.data.snapshot()[STACK] as? ByteArray
                if(raw!=null) buffer.writeBareByteArray(raw) else buffer.writeItemStack(ItemStack(requireNotNull(buffer.session.registries.item[rule.item])))
                buffer.writeBoolean(rule.fuzzy)
            } else {
                buffer.writeVarInt(7);buffer.writeBoolean(filter.enabled);buffer.writeBoolean(rule.fuzzy)
                val item=requireNotNull(buffer.session.registries.item[rule.item]);buffer.writeItemStack(ItemStack(item,nbt=NbtProperty(rule.data.snapshot())))
            }
            is MachineItemRule.Pattern -> {
                require(accepts(rule.kind,rule.value));buffer.writeVarInt(if(rule.kind==MachineItemRule.Pattern.Kind.NAMESPACE)8 else 9)
                buffer.writeBoolean(filter.enabled);buffer.writeString(rule.value)
            }
        }
    }
}
