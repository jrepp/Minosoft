/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.minosoft.data.container.machine.MachineStoredItem
import de.bixilon.minosoft.data.container.machine.MachineItemCatalogState
import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.stack.StackableItem
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.NetworkVarLong
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Source item UUIDs and zero-count tombstones terminate at immutable virtual storage references. */
internal object MekanismQIOCatalogCodec {
    data class Entry(val key:String?,val item:ResourceLocation,val metadata:ImmutableNbtCompound,val count:Long,val maximumStackSize:Int) {
        fun stored()=MachineStoredItem(key,item,metadata,count,maximumStackSize)
    }
    class Packet(val capacity:Long,val typeCapacity:Int,entries:List<Entry>) {
        val entries=java.util.List.copyOf(entries)
    }
    private fun flag(buffer:PlayInByteBuffer)=buffer.readUnsignedByte().also {require(it in 0..1)}==1
    fun read(buffer:PlayInByteBuffer):Packet {
        require(buffer.size<=1048576)
        val capacity=NetworkVarLong.read(buffer);val typeCapacity=buffer.readVarInt();val count=buffer.readVarInt()
        require(capacity>=0L && typeCapacity>=0 && count in 0..65536)
        val entries=List(count) {
            require(flag(buffer)) {"A stored type must have a representative item."}
            val item=requireNotNull(buffer.readRegistryItemOrNull(buffer.session.registries.item))
            require(buffer.readUnsignedByte()==1) {"The source stored-type representative must have count one."}
            val metadata=ImmutableNbtCompound(BoundedNetworkNbt.read(buffer).toJsonObject().orEmpty())
            val key=if(flag(buffer))buffer.readUUID().toString() else null
            val quantity=NetworkVarLong.read(buffer);require(quantity>=0L)
            val maximum=(item as? StackableItem)?.maxStackSize ?: 1;require(maximum in 1..65535)
            Entry(key,item.identifier,metadata,quantity,maximum)
        }
        require(buffer.offset==buffer.size)
        require(entries.mapNotNull {it.key}.distinct().size==entries.count {it.key!=null}) {"Duplicate stored-type UUID."}
        require(entries.map {it.item to it.metadata}.distinct().size==entries.size) {"Duplicate stored item identity."}
        return Packet(capacity,typeCapacity,entries)
    }
    fun apply(previous:MachineItemCatalogState?,packet:Packet,batch:Boolean):MachineItemCatalogState {
        require(batch || previous!=null) {"A full stored-item snapshot is required before deltas."}
        if(batch) {
            require(packet.entries.all {it.count>0L})
            return MachineItemCatalogState(packet.entries.map {it.stored()},packet.capacity,packet.typeCapacity)
        }
        fun identity(key:String?,item:ResourceLocation,metadata:ImmutableNbtCompound):Any = key ?: (item to metadata)
        val values=LinkedHashMap<Any,MachineStoredItem>()
        for(item in requireNotNull(previous).items)values[identity(item.key,item.item,item.metadata)]=item
        for(entry in packet.entries) {
            val key=identity(entry.key,entry.item,entry.metadata);val old=values[key]
            if(old!=null)require(old.item==entry.item && old.metadata==entry.metadata) {"A stored-type UUID changed identity."}
            if(entry.count==0L)values.remove(key) else values[key]=entry.stored()
        }
        require(values.size<=65536)
        return MachineItemCatalogState(values.values.toList(),packet.capacity,packet.typeCapacity)
    }
}
