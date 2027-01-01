/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.modding.runtime.content.RemoteRegistryMapping
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

class ImmersiveEngineeringStructuresIntegrationTest {
    @Test fun `original login templates publish native palettes atomically and retire per session`() {
        val catalogPath=System.getenv("MINOSOFT_IE_STRUCTURE_CATALOG") ?: throw SkipException("Set original structure catalog")
        val packetPath=System.getenv("MINOSOFT_IE_STRUCTURE_PACKET") ?: throw SkipException("Set original structure login payload")
        val catalog=RemoteRegistryCatalogReader.read(Path.of(catalogPath))
        assertTrue(catalog.fingerprint in setOf(
            "d987fa99564cfa9019b1bca1d8dc1c2b63f95b361c79fa22538f24a999c736b4",
            "0f24f31e1c4114a7c56acb6ef0c2c925cede6e35b7cb7293d3bf719438ec259c",
        ))
        val bytes=Files.readAllBytes(Path.of(packetPath))
        assertEquals(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
            "66144ff141e801823826f343137c5808b914e76784991613b6bd848b04bc0adf")
        IT.VERSION
        val sessions=List(2) { createSession(version="1.20.4") }
        val channel=ImmersiveEngineeringStructures.CHANNEL
        val decoder=ImmersiveEngineeringStructures(catalog)
        SessionContentBridge.register("test:ie-structures-content",catalog.externalContent()) { it in sessions }.use {
            for(session in sessions) {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                RemoteRegistryMapping.prepare(session,catalog).commit()
            }
            val session=sessions[0];val lease=decoder.register("test:ie-structures")
            try {
                assertTrue(ClientPayloadChannels.dispatch(session,channel,bytes))
                val accepted=session.registries.structures.snapshot();val values=accepted.structures
                assertEquals(values.size,22);assertEquals(values.values.sumOf { it.parts.size },1364)
                assertEquals(values.values.sumOf { structure -> structure.parts.count { it.nbt!=null } },52)
                val crusher=values.getValue(ResourceLocation.of("immersiveengineering:multiblocks/crusher"))
                assertEquals(listOf(crusher.sizeX,crusher.sizeY,crusher.sizeZ),listOf(5,3,3));assertEquals(crusher.parts.size,45)
                assertEquals(crusher.parts.count { it.state.block.identifier.toString()=="minecraft:hopper" },9)
                assertEquals(crusher.parts.count { it.state.block.identifier.toString()=="minecraft:air" },7)
                val furnace=values.getValue(ResourceLocation.of("immersiveengineering:multiblocks/blast_furnace"))
                assertEquals(listOf(furnace.sizeX,furnace.sizeY,furnace.sizeZ),listOf(3,3,3));assertEquals(furnace.parts.size,27)
                assertTrue(furnace.parts.all { it.state.block.identifier.toString()=="immersiveengineering:blastbrick" })
                val nbt=requireNotNull(crusher.parts.first { it.nbt!=null }.nbt)
                val exported=nbt.snapshot().toMutableMap();exported["test:mutation"]=1
                assertFalse(nbt.matches(exported));assertTrue(nbt.matches(nbt.snapshot()))
                assertTrue(sessions[1].registries.structures.snapshot().structures.isEmpty())
                assertTrue(ClientPayloadChannels.dispatch(sessions[1],channel,bytes))
                assertEquals(sessions[1].registries.structures.snapshot().structures.size,22)
                fun position(x: Int,y: Int,z: Int) = ((x.toLong() and 0x3ffffffL) shl 38) or ((z.toLong() and 0x3ffffffL) shl 12) or (y.toLong() and 0xfffL)
                fun packet(size: Long=position(1,1,1),parts: Int=1,state: Int=0,partPosition: Long=0,tag: Any?=null) = OutByteBuffer().apply {
                    writeVarInt(1);writeLong(size);writeString("test:fragment");writeVarInt(parts)
                    repeat(parts.coerceAtMost(2)) { writeVarInt(state);writeLong(partPosition);writeNBT(tag,false,false) }
                }.toArray()
                val duplicate=OutByteBuffer().apply { writeVarInt(2);repeat(2) { writeLong(position(1,1,1));writeString("test:same");writeVarInt(0) } }.toArray()
                val bad=listOf(bytes.copyOf(10),bytes+byteArrayOf(0),OutByteBuffer().apply { writeVarInt(257) }.toArray(),
                    OutByteBuffer().apply { writeVarInt(-1) }.toArray(),packet(size=0),packet(state=1_000_000),
                    packet(partPosition=position(1,0,0)),packet(tag=1),packet(size=position(2,1,1),parts=2),
                    packet(size=position(256,256,256),parts=65_537),duplicate)
                for(payload in bad) {
                    expectThrows(Exception::class.java) { ClientPayloadChannels.dispatch(session,channel,payload) }
                    assertEquals(session.registries.structures.snapshot(),accepted,"Malformed data must retain the complete prior snapshot")
                }
                println("IE_NATIVE_STRUCTURES templates=${values.size} blocks=${values.values.sumOf { it.parts.size }} nbt=52")
            } finally { lease.close() }
            lease.close()
            for(session in sessions) assertTrue(session.registries.structures.snapshot().structures.isEmpty())
            assertFalse(ClientPayloadChannels.dispatch(session,channel,bytes))
        }
        val unmapped=createSession(version="1.20.4")
        decoder.register("test:ie-structure-unmapped").use {
            expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(unmapped,channel,bytes) }
        }
    }
}
