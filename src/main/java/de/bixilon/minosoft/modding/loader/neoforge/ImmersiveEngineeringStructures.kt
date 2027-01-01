/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.structure.BlockStructure
import de.bixilon.minosoft.data.world.structure.BlockStructureCatalog
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import java.util.WeakHashMap

/** Original template synchronization ends here; shared catalogs contain only native structure data. */
class ImmersiveEngineeringStructures(private val catalog: RemoteRegistryCatalog) {
    private val states=catalog.blocks.flatMap { block -> block.states.map { it.networkId } }.toSet()
    init {
        require(catalog.minecraft=="1.20.4" && catalog.loader=="neoforge" && catalog.loaderVersion=="20.4.253" && catalog.mods["immersiveengineering"]=="11.7.0-184")
    }
    fun register(owner: String): AutoCloseable {
        val contributions=WeakHashMap<PlaySession,BlockStructureCatalog.Contribution>()
        val receiver=ClientPayloadChannels.register(owner,CHANNEL) { context ->
            val session=context.session
            require(session.version.name=="1.20.4" && session.registries.remoteRegistryIds?.sourceFingerprint==catalog.fingerprint) { "Structure synchronization requires mapped source registries." }
            val candidate=decode(PlayInByteBuffer(context.copyPayload(),session))
            val contribution=synchronized(contributions) { contributions.getOrPut(session) { session.registries.structures.acquire(owner) } }
            contribution.replace(candidate)
        }
        return AutoCloseable {
            var failure: Throwable?=null
            try { receiver.close() } catch(error: Throwable) { failure=error }
            val retired=synchronized(contributions) { contributions.values.toList().also { contributions.clear() } }
            for(contribution in retired) try { contribution.close() } catch(error: Throwable) {
                val previous=failure;if(previous==null) failure=error else previous.addSuppressed(error)
            }
            failure?.let { throw it }
        }
    }
    private fun decode(buffer: PlayInByteBuffer): Map<ResourceLocation,BlockStructure> {
        require(buffer.size<=ClientPayloadChannels.MAX_PAYLOAD_BYTES)
        fun count(max: Int): Int=buffer.readVarInt().also { require(it in 0..max) { "Structure collection exceeds its budget." } }
        val result=linkedMapOf<ResourceLocation,BlockStructure>();var total=0
        repeat(count(256)) {
            val size=buffer.readBlockPosition();require(size.x in 1..256 && size.y in 1..256 && size.z in 1..256)
            val length=count(256);val name=buffer.readString(length)
            require(name.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
            val id=ResourceLocation.of(name)
            val volume=Math.multiplyExact(Math.multiplyExact(size.x,size.y),size.z)
            val parts=List(count(minOf(volume,65_536-total))) {
                val raw=count(1_000_000);require(raw in states) { "Unknown source structure state: $raw" }
                val state=requireNotNull(buffer.session.registries.blockState.forceGet(raw)) { "Unmapped source structure state: $raw" }
                val position=buffer.readBlockPosition()
                val rawNbt=BoundedNetworkNbt.read(buffer)
                val nbt=rawNbt?.let { compound ->
                    require(compound is Map<*,*>) { "Structure block NBT must be a compound." }
                    ImmutableNbtCompound(compound.entries.associate { (key,value) -> require(key is String && value!=null);key to value })
                }
                BlockStructure.Part(position.x,position.y,position.z,state,nbt)
            }
            total+=parts.size
            require(result.putIfAbsent(id,BlockStructure(size.x,size.y,size.z,parts))==null) { "Duplicate synchronized structure: $id" }
        }
        require(buffer.offset==buffer.size) { "Trailing structure synchronization bytes." }
        return result
    }
    companion object { val CHANNEL=ResourceLocation.of("immersiveengineering:multiblock_sync") }
}
