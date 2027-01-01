/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.NetworkVarLong

/** Exact original byte-array tracker envelope; no source Frequency object enters native state. */
internal object MekanismQIOFrequencyCodec {
    private fun envelope(buffer: PlayInByteBuffer): PlayInByteBuffer {
        val length=buffer.readVarInt();require(length in 1..65536 && length<=buffer.size-buffer.offset)
        return PlayInByteBuffer(buffer.readByteArray(length),buffer.session)
    }
    private fun flag(buffer: PlayInByteBuffer)=buffer.readUnsignedByte().also {require(it in 0..1)}==1
    private fun text(buffer: PlayInByteBuffer,limit: Int): String {
        val bytes=buffer.readVarInt();require(bytes in 0..limit*4 && bytes<=buffer.size-buffer.offset)
        val decoder=Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        val result=decoder.decode(java.nio.ByteBuffer.wrap(buffer.readByteArray(bytes))).toString();require(result.length<=limit && result.none {it.isISOControl()});return result
    }
    private fun frequency(buffer: PlayInByteBuffer): MachineFrequency {
        val name=text(buffer,16);require(name.isNotEmpty())
        val owner=if(flag(buffer))buffer.readUUID() else null
        val ownerName=text(buffer,38)
        val mode=buffer.readVarInt();require(mode in 0..2)
        val count=NetworkVarLong.read(buffer);val capacity=NetworkVarLong.read(buffer)
        val types=buffer.readVarInt();val typeCapacity=buffer.readVarInt();val color=buffer.readVarInt();require(color in 0..17)
        return MachineFrequency(MachineFrequencyIdentity(name,MachineAccessMode.entries[mode],owner),ownerName,MekanismPrimaryColors.defaults[color],MachineGaugeState(count,capacity),MachineGaugeState(types.toLong(),typeCapacity.toLong()))
    }
    fun selected(buffer: PlayInByteBuffer): MachineFrequency? {
        val reader=envelope(buffer);val result=if(flag(reader))frequency(reader) else null
        require(reader.offset==reader.size);return result
    }
    fun list(buffer: PlayInByteBuffer,mode: MachineAccessMode): List<MachineFrequency> {
        val reader=envelope(buffer);val count=reader.readVarInt();require(count in 0..1024)
        val result=List(count){frequency(reader)};require(reader.offset==reader.size)
        require(result.all {it.identity.mode==mode} && result.map {it.identity}.distinct().size==result.size)
        return java.util.List.copyOf(result)
    }
}
