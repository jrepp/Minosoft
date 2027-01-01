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
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertNoPacket
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertPacket
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

@Test(groups = ["modding", "neoforge"])
class NeoForgeHandshakeIntegrationTest {
    fun `catalog mismatch cannot be acknowledged or retried into a successful handshake`() {
        val path = System.getenv("MINOSOFT_REFERENCE_CATALOG") ?: throw SkipException("Set MINOSOFT_REFERENCE_CATALOG to an upstream registry export.")
        val catalog = RemoteRegistryCatalogReader.read(Path.of(path))
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val owner = "test:neoforge-handshake"
        val handshake = NeoForgeHandshake(catalog, NeoForgeNetworkOffer(emptyList(), emptyList()))
        fun receive(name: String, bytes: ByteArray): Boolean = ConfigurationPayloadHandlers.handle(session, ResourceLocation.of(name), bytes)
        SessionContentBridge.register(owner, catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            val registration = handshake.register(owner)
            try {
                assertTrue(receive("neoforge:register", byteArrayOf(0, 0)))
                val reply = session.assertPacket(ChannelC2SP::class.java)
                assertEquals(reply.channel.toString(), "neoforge:register")
                assertEquals(reply.data.toList(), listOf<Byte>(0, 0))
                assertTrue(receive("neoforge:network", byteArrayOf(0, 0)))
                assertTrue(receive("neoforge:frozen_registry_sync_start", OutByteBuffer().apply { writeVarInt(1); writeString("minecraft:block") }.toArray()))
                val invalid = OutByteBuffer().apply { writeString("minecraft:block"); writeVarInt(1); writeVarInt(0); writeString("minecraft:stone"); writeVarInt(0) }.toArray()
                assertTrue(runCatching { receive("neoforge:frozen_registry", invalid) }.exceptionOrNull() is IllegalArgumentException)
                assertEquals(handshake.snapshot().single().registries, 0)
                assertEquals(handshake.snapshot().single().mappedStates, 0)
                assertTrue(handshake.snapshot().single().failure != null)
                assertTrue(runCatching { receive("neoforge:frozen_registry_sync_completed", byteArrayOf()) }.exceptionOrNull() is IllegalArgumentException)
                assertNull(session.registries.blockState.forceGet(catalog.blocks.first { !it.id.startsWith("minecraft:") }.states.first().networkId))
                session.assertNoPacket()
                registration.close()
                registration.close()
                assertTrue(owner !in ConfigurationPayloadHandlers.owners())
                assertTrue(handshake.snapshot().isEmpty())
            } finally {
                registration.close()
            }
        }
    }
}
