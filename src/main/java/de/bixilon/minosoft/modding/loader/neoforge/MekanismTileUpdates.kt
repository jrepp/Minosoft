/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.chunk.update.block.BlockEntityDataUpdate
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Pinned PacketUpdateTile envelope ends here. Only explicitly adapted data hosts consume tags. */
object MekanismTileUpdates {
    val channel = ResourceLocation.of("mekanism:update_tile")
    fun register(owner: String): AutoCloseable = ClientPayloadChannels.register(owner, channel) { context ->
        require(context.size <= 65_536) { "Reduced tile update exceeds byte budget" }
        val session = context.session
        val buffer = PlayInByteBuffer(context.copyPayload(), session)
        val position = buffer.readBlockPosition()
        val tag = requireNotNull(BoundedNetworkNbt.read(buffer).toJsonObject()) { "Missing tile update compound" }
        require(buffer.offset == buffer.size) { "Trailing tile update bytes" }
        val chunk = session.world.chunks[position.chunkPosition] ?: return@register
        when (val entity = chunk.getBlockEntity(position.inChunkPosition)) {
            is MekanismQIOBlockEntity -> {
                val before=entity.visuals();entity.updateNBT(tag)
                if(before!=entity.visuals())BlockEntityDataUpdate(chunk,position.inChunkPosition).fire(session)
            }
            is MekanismBoundingBlockEntity -> entity.updateNBT(tag)
            is MekanismFluidTankBlockEntity -> entity.updateNBT(tag)
            is MekanismProcessorBlockEntity -> entity.updateNBT(tag)
            is MekanismEnergyCubeBlockEntity -> {
                val before = entity.sideStates()
                entity.updateNBT(tag)
                // The retained core samples alpha directly; only changed static ports need a section bake.
                if (!before.contentEquals(entity.sideStates())) BlockEntityDataUpdate(chunk, position.inChunkPosition).fire(session)
            }
            is MekanismTransmitterBlockEntity -> {
                val before=entity.modelPartSelection();val colors=entity.modelTints().array
                entity.updateNBT(tag)
                if(!before.contentEquals(entity.modelPartSelection()) || !colors.contentEquals(entity.modelTints().array))
                    BlockEntityDataUpdate(chunk,position.inChunkPosition).fire(session)
            }
            is MekanismCableBlockEntity -> {
                val before = entity.visuals()
                entity.updateNBT(tag)
                if (!before.contentEquals(entity.visuals())) BlockEntityDataUpdate(chunk, position.inChunkPosition).fire(session)
            }
        }
    }
}
