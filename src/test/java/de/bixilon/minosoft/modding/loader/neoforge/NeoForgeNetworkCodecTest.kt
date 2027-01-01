/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

class NeoForgeNetworkCodecTest {
    @Test
    fun `generator channels extend only the selected two module contract`() {
        val offer = MekanismNetworkContract.offer(true)
        assertEquals(offer.configuration, MekanismNetworkContract.offer.configuration)
        val added = offer.play.filter { it.id.namespace == "mekanismgenerators" }
        assertEquals(added.map { it.id.path }.toSet(), setOf("gui_interact", "tile_button"))
        assertTrue(added.all { it.version == "10.5.20" && it.flow == NeoForgePacketFlow.SERVERBOUND && !it.optional })
        assertEquals(MekanismNetworkContract.offer.play, offer.play.filter { it.id.namespace != "mekanismgenerators" })
    }

    @Test
    fun `wire schema matches NeoForge query component field order`() {
        // Independent fixture follows ModdedNetworkQueryPayload/Component in 20.4.253.
        val bytes = OutByteBuffer().apply {
            writeVarInt(1)
            writeString("mekanism:batch_security")
            writeBoolean(true)
            writeString("10.5.20")
            writeBoolean(true)
            writeVarInt(1) // PacketFlow.CLIENTBOUND
            writeBoolean(false)
            writeVarInt(0)
        }.toArray()
        val offer = NeoForgeNetworkCodec.decodeQuery(bytes)
        assertEquals("mekanism:batch_security", offer.configuration.single().id.toString())
        assertEquals("10.5.20", offer.configuration.single().version)
        assertEquals(NeoForgePacketFlow.CLIENTBOUND, offer.configuration.single().flow)
        assertEquals(false, offer.configuration.single().optional)
        assertEquals(bytes.toList(), NeoForgeNetworkCodec.encodeQuery(offer).toList())
        assertEquals(NeoForgeNetworkOffer(emptyList(), emptyList()), NeoForgeNetworkCodec.decodeQuery(byteArrayOf(0, 0)))
    }

    @Test
    fun `negotiated schema retains unversioned channels and rejects duplicate null values`() {
        val bytes = OutByteBuffer().apply {
            writeVarInt(1)
            writeString("neoforge:frozen_registry")
            writeBoolean(false)
            writeVarInt(1)
            writeString("mekanism:update_tile")
            writeBoolean(true)
            writeString("10.5.20")
        }.toArray()
        val setup = NeoForgeNetworkCodec.decodeSetup(bytes)
        assertEquals(mapOf(ResourceLocation.of("neoforge:frozen_registry") to null), setup.configuration)
        assertEquals(mapOf(ResourceLocation.of("mekanism:update_tile") to "10.5.20"), setup.play)
        val duplicate = OutByteBuffer().apply {
            writeVarInt(2)
            repeat(2) { writeString("test:duplicate"); writeBoolean(false) }
            writeVarInt(0)
        }.toArray()
        assertFailsWith<IllegalArgumentException> { NeoForgeNetworkCodec.decodeSetup(duplicate) }
    }

    @Test
    fun `query rejects counts enum overflow invalid identifiers booleans and trailing bytes`() {
        val invalid = listOf(
            byteArrayOf(), byteArrayOf(0, 0, 1), byteArrayOf(-1, -1, -1, -1, 127),
            byteArrayOf(-128, -128, -128, -128, -128, 0),
            OutByteBuffer().apply { writeVarInt(4097) }.toArray(),
            OutByteBuffer().apply { writeVarInt(1); writeString("Bad:channel"); writeBoolean(false); writeBoolean(false); writeBoolean(false); writeVarInt(0) }.toArray(),
            OutByteBuffer().apply { writeVarInt(1); writeString("test:channel"); writeByte(2) }.toArray(),
            OutByteBuffer().apply { writeVarInt(1); writeString("test:channel"); writeBoolean(false); writeBoolean(true); writeVarInt(2) }.toArray(),
            byteArrayOf(1, 2, -61, 40), // Invalid UTF-8 identifier.
        )
        for (bytes in invalid) assertFails { NeoForgeNetworkCodec.decodeQuery(bytes) }
        assertFails { NeoForgeNetworkCodec.decodeQuery(ByteArray(NeoForgeNetworkCodec.MAX_PAYLOAD_BYTES + 1)) }
    }

    @Test
    fun `query rejects duplicate component declarations and oversized versions`() {
        val component = NeoForgeNetworkComponent(ResourceLocation.of("test:channel"), null, null, true)
        assertFails { NeoForgeNetworkCodec.encodeQuery(NeoForgeNetworkOffer(listOf(component, component), emptyList())) }
        assertFails { NeoForgeNetworkCodec.encodeQuery(NeoForgeNetworkOffer(listOf(component.copy(version = "x".repeat(1025))), emptyList())) }
    }
}
