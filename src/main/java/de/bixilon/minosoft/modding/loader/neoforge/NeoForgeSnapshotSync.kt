/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.InByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap

/** Optional original-server configuration task; publishes only complete, session-bound declarations. */
class NeoForgeSnapshotSync<T: Any>(private val catalog: RemoteRegistryCatalog,private val channel: ResourceLocation,private val ackChannel: ResourceLocation,
    private val decode: (ByteArray,RemoteRegistryCatalog)->T,
    private val acknowledge: (PlaySession,ByteArray)->Unit = { session,bytes -> session.connection.send(ChannelC2SP(ackChannel,bytes,rawData=true)) }) {
    private class State<T: Any> {
        var nonce: UUID?=null
        var catalogSize=0;var declarationSize=0;var offset=0
        var digest=byteArrayOf()
        var bytes: ByteArray?=null
        @Volatile var published: T?=null
        var failed=false
    }
    private val states=Collections.synchronizedMap(WeakHashMap<PlaySession,State<T>>())
    fun snapshot(session: PlaySession): T? = synchronized(states) { states[session]?.published }
    fun register(owner: String): AutoCloseable {
        val lease=ConfigurationPayloadHandlers.register(owner) { session,channel,payload ->
            if(channel!=this.channel) false else { receive(session,payload);true }
        }
        return AutoCloseable { lease.close();states.clear() }
    }
    private fun receive(session: PlaySession,payload: ByteArray) {
        val state=synchronized(states) {
            require(states.size<16 || session in states) { "Too many declaration synchronization sessions." }
            states.getOrPut(session) { State<T>() }
        }
        synchronized(state) {
            try {
                require(!state.failed && state.published==null) { "Repeated or previously failed declaration synchronization." }
                require(payload.size in 69..CHUNK_BYTES+68)
                val input=InByteBuffer(payload);require(input.readInt()==1)
                val nonce=UUID(input.readLong(),input.readLong())
                val catalogSize=input.readInt();require(catalogSize in 1..RemoteRegistryCatalogReader.MAX_BYTES)
                val declarationSize=input.readInt();require(declarationSize in 1..10*1024*1024)
                val offset=input.readInt();val digest=input.readByteArray(32)
                val length=input.readInt();require(length in 1..CHUNK_BYTES && length==input.size-input.offset)
                val total=Math.addExact(catalogSize,declarationSize)
                require(offset==state.offset && length==minOf(CHUNK_BYTES,total-offset))
                if(state.nonce==null) {
                    require(session.registries.remoteRegistryIds?.sourceFingerprint==catalog.fingerprint) { "Declarations arrived before registry mapping." }
                    state.nonce=nonce;state.catalogSize=catalogSize;state.declarationSize=declarationSize
                    state.digest=digest;state.bytes=ByteArray(total)
                }
                require(state.nonce==nonce && state.catalogSize==catalogSize && state.declarationSize==declarationSize && state.digest.contentEquals(digest))
                val bytes=requireNotNull(state.bytes)
                input.readByteArray(length).copyInto(bytes,offset);state.offset+=length
                if(state.offset==total) {
                    require(MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(bytes),digest)) { "Declaration transfer digest differs." }
                    val peer=RemoteRegistryCatalogReader.decode(bytes.copyOfRange(0,catalogSize))
                    require(peer.minecraft==catalog.minecraft && peer.loader==catalog.loader && peer.loaderVersion==catalog.loaderVersion &&
                        peer.mods==catalog.mods && peer.blocks==catalog.blocks) { "Declaration catalog changes pinned content." }
                    require(peer.registries==session.registries.remoteRegistryIds?.entries) { "Declaration catalog differs from negotiated session IDs." }
                    val candidate=decode(bytes.copyOfRange(catalogSize,total),peer)
                    val ack=OutByteBuffer().apply { writeLong(nonce.mostSignificantBits);writeLong(nonce.leastSignificantBits) }.toArray()+digest
                    // If sending fails, the candidate must never become available to recipe consumers.
                    acknowledge(session,ack)
                    state.published=candidate;state.bytes=null
                }
            } catch(failure: Throwable) {
                state.failed=true;state.bytes=null;state.published=null
                throw failure
            }
        }
    }
    companion object {
        const val CHUNK_BYTES=32*1024
        fun offer(base: NeoForgeNetworkOffer,chunk: ResourceLocation,ack: ResourceLocation): NeoForgeNetworkOffer = base.copy(configuration=base.configuration+listOf(
            NeoForgeNetworkComponent(chunk,"1",NeoForgePacketFlow.CLIENTBOUND,true),NeoForgeNetworkComponent(ack,"1",NeoForgePacketFlow.SERVERBOUND,true)))
    }
}
