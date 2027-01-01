/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.data.world.chunk.update.WorldUpdateTestUtil.collectUpdates
import de.bixilon.minosoft.data.world.chunk.update.block.BlockEntityDataUpdate
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class MekanismTileUpdatesIntegrationTest {
    @Test
    fun `source reduced updates preserve atomic state and only changed ports invalidate static meshes`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact two-module pack"))
        val target = NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session = createSession(worldSize=1,version="1.20.4")
        val position = BlockPosition(0,4,0)
        fun packet(data: Map<String,Any>, at: BlockPosition = position) = PlayOutByteBuffer(session).apply {
            writeBlockPosition(at); writeNBT(data,false,false)
        }.toArray()
        fun send(data: Map<String,Any>) = ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(data))
        MekanismEnergyCubeWorldModels.register("test:tile-host").use {
            SessionContentBridge.register("test:tile-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("mekanism:basic_energy_cube")]).states.default
                val chunk = requireNotNull(session.world.chunks[position.chunkPosition])
                val entity = chunk.applyBlockEntityData(position.inChunkPosition,mapOf("scale" to 1f)) as MekanismEnergyCubeBlockEntity
                val updates = session.world.collectUpdates()
                MekanismTileUpdates.register("test:tile-update").use {
                    for (alpha in listOf(.5f,0f,1f)) {
                        assertTrue(send(mapOf("scale" to alpha)))
                        assertEquals(entity.energyScale,alpha)
                    }
                    assertEquals(updates.filterIsInstance<BlockEntityDataUpdate>().size,0,"Core alpha changes must not rebake terrain")
                    assertTrue(send(mapOf("componentConfig" to mapOf("config0" to IntArray(6)),"scale" to .25f)))
                    assertEquals(entity.sideStates(),IntArray(6))
                    assertEquals(updates.filterIsInstance<BlockEntityDataUpdate>().size,1)
                    assertTrue(send(mapOf("componentConfig" to mapOf("config0" to IntArray(6)))))
                    assertEquals(updates.filterIsInstance<BlockEntityDataUpdate>().size,1,"Unchanged ports do not rebake terrain")
                    expectThrows(IllegalArgumentException::class.java) { send(mapOf("componentConfig" to mapOf("config0" to intArrayOf(4)),"scale" to 2f)) }
                    assertEquals(entity.energyScale,.25f); assertEquals(entity.sideStates(),IntArray(6))
                    val valid = packet(mapOf("scale" to 0f))
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,valid+byteArrayOf(0)) }
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,ByteArray(65_537)) }
                    assertEquals(entity.energyScale,.25f)
                    val chunks = session.world.chunks.size
                    ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(mapOf("scale" to 0f),BlockPosition(1024,4,1024)))
                    assertEquals(session.world.chunks.size,chunks,"Unloaded source updates do not create chunks")
                }
                assertFalse(send(mapOf("scale" to 0f)),"Closed source receiver must be removed")
                assertEquals(entity.energyScale,.25f)
            }
        }
    }
}
