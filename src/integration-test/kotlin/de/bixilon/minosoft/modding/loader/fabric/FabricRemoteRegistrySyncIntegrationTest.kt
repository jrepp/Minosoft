/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.entities.entities.LivingEntity
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertPacket
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertNoPacket
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.charset.StandardCharsets
import java.util.UUID

@Test(groups = ["fabric", "entities"])
class FabricRemoteRegistrySyncIntegrationTest {
    fun `lab passable surfaces remain selectable without obstructing movement`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val block = FabricContentBlock(ResourceLocation.of("test:reeds"), session,
            FabricContentDefinition("test:reeds", true, true, emptyMap(), true, 0), passable = true)
        val state = block.states.single()
        assertNull(block.getCollisionShape(state))
        assertTrue(block.getOutlineShape(state) != null)
    }

    fun `belt render states preserve carpet collision while ramps remain passable`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val carpet = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:white_carpet")])
        val properties = mapOf("facing" to listOf("north", "east", "south", "west"), "flipped" to listOf("false", "true"))
        for (ramp in listOf(false, true)) {
            val id = if (ramp) "test:ramp" else "test:corner"
            val block = FabricContentBlock(ResourceLocation.of(id), session,
                FabricContentDefinition(id, true, true, properties, true, 0), if (ramp) null else carpet, passable = ramp)
            assertEquals(block.states.map { it.properties }.distinct().size, 8)
            for (state in block.states) {
                if (ramp) {
                    assertNull(block.getCollisionShape(state))
                    assertTrue(block.getOutlineShape(state) != null)
                } else {
                    assertEquals(block.getCollisionShape(state), (carpet as CollidableBlock).getCollisionShape(carpet.states.single()))
                    assertEquals(block.getOutlineShape(state), (carpet as OutlinedBlock).getOutlineShape(carpet.states.single()))
                }
            }
        }
    }

    fun `glow panel shape follows its mount and preserves block light across dye changes`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val props = mapOf("panel" to (0..95).map(Int::toString))
        val block = FabricContentBlock(ResourceLocation.of("test:panel"), session,
            FabricContentDefinition("test:panel", true, true, props, true, 15), mountedPanel = true)
        val shapes = block.states.map { state ->
            assertEquals(state.luminance, 15)
            assertEquals(block.getCollisionShape(state), block.getOutlineShape(state))
            requireNotNull(block.getOutlineShape(state))
        }
        assertEquals(shapes.size, 96)
        assertEquals(shapes.distinct().size, 6)
    }

    fun `lab screen masks match iron bar collision and outline in every direction`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val template = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:iron_bars")])
        val properties = mapOf("links" to (0..15).map { it.toString() })
        val block = FabricContentBlock(ResourceLocation.of("test:lattice"), session,
            FabricContentDefinition("test:lattice", true, true, properties, true, 0), template)
        assertEquals(block.states.count(), 16)
        for (state in block.states) {
            val mask = state.properties.values.single().toString().toInt()
            val expected = template.states.single { candidate ->
                candidate.properties.all { (key, value) ->
                    val bit = mapOf("north" to 1, "east" to 2, "south" to 4, "west" to 8, "waterlogged" to 0).getValue(key.name)
                    value == key.parse(((mask and bit) != 0).toString())
                }
            }
            assertEquals(block.getCollisionShape(state), (template as CollidableBlock).getCollisionShape(expected))
            assertEquals(block.getOutlineShape(state), (template as OutlinedBlock).getOutlineShape(expected))
        }
    }

    fun `lab stair and slab state shapes match native geometry`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val water = listOf("true", "false")
        for ((kind, properties) in mapOf(
            "stairs" to mapOf("facing" to listOf("north", "south", "east", "west"), "half" to listOf("top", "bottom"),
                "shape" to listOf("straight", "inner_left", "inner_right", "outer_left", "outer_right"), "waterlogged" to water),
            "slab" to mapOf("type" to listOf("top", "bottom", "double"), "waterlogged" to water),
        )) {
            val template = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:brick_$kind")])
            val block = FabricContentBlock(ResourceLocation.of("test:roof_$kind"), session,
                FabricContentDefinition("test:roof_$kind", true, true, properties), template)
            assertEquals(block.states.count(), if (kind == "stairs") 80 else 6)
            for (state in block.states) {
                val expected = template.states.single { candidate ->
                    state.properties.all { (k, v) ->
                        val property = candidate.properties.keys.single { it.name == k.name }
                        candidate.properties[property] == property.parse(v)
                    }
                }
                assertEquals(block.getCollisionShape(state), (template as CollidableBlock).getCollisionShape(expected))
                assertEquals(block.getOutlineShape(state), (template as OutlinedBlock).getOutlineShape(expected))
                assertEquals(block.getLightProperties(state), template.getLightProperties(expected))
                val fixed = FabricContentBlock(ResourceLocation.of("test:fixed_$kind"), session,
                    FabricContentDefinition("test:fixed_$kind", true, true, emptyMap()), template,
                    fixed = state.properties.entries.associate { it.key.name to it.value.toString() })
                assertEquals(fixed.getCollisionShape(fixed.states.single()), block.getCollisionShape(state))
            }
        }
    }

    fun `duplicate remote block ids fail before registry state or completion`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val provider = FabricRemoteRegistrySync.install("test:duplicate-blocks")
        try {
            val payload = OutByteBuffer().apply {
                writeVarInt(1); writeString(""); writeVarInt(1); writeString("block")
                writeVarInt(1); writeString("test"); writeVarInt(2)
                writeVarInt(7); writeVarInt(1); writeString("first")
                writeVarInt(0); writeVarInt(1); writeString("second")
            }.toArray()
            assertTrue(FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, payload))
            val failure = runCatching { FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, byteArrayOf()) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException && failure.message.orEmpty().contains("duplicate raw IDs"))
            assertNull(FabricRemoteRegistrySync.state(session))
            session.assertNoPacket()
        } finally {
            provider.close()
        }
    }

    fun `configuration handshake materializes a routed remote living entity at its server id`() {
        IT.VERSION // initialize the integration-test version catalog
        val session = createSession(version = "1.20.4")
        val identifier = ResourceLocation.of("test:remote_animal")
        val provider = FabricRemoteRegistrySync.install("test:fabric-api")
        val definition = FabricRemoteRegistrySync.register(
            "test:dependent-mod",
            listOf(FabricRemoteEntityDefinition(identifier, 1.25f, 2.5f)),
        )
        try {
            val advertised = FabricRemoteRegistrySync.COMPLETE.toString().toByteArray(StandardCharsets.US_ASCII)
            assertTrue(ConfigurationPayloadHandlers.handle(session, FabricRemoteRegistrySync.REGISTER, advertised))
            val registration = session.assertPacket(ChannelC2SP::class.java)
            assertEquals(registration.channel, FabricRemoteRegistrySync.REGISTER)
            assertTrue(registration.rawData)
            assertEquals(
                registration.data.toString(StandardCharsets.US_ASCII).split('\u0000'),
                listOf(FabricRemoteRegistrySync.DIRECT.toString(), "minosoft:registry_sync"),
            )

            val direct = directEntityRegistry(identifier, 250)
            assertTrue(ConfigurationPayloadHandlers.handle(session, FabricRemoteRegistrySync.DIRECT, direct))
            assertTrue(ConfigurationPayloadHandlers.handle(session, FabricRemoteRegistrySync.DIRECT, byteArrayOf()))
            val complete = session.assertPacket(ChannelC2SP::class.java)
            assertEquals(complete.channel, FabricRemoteRegistrySync.COMPLETE)
            assertTrue(complete.rawData)
            assertTrue(complete.data.isEmpty())

            val type = requireNotNull(session.registries.entityType.getOrNull(250))
            assertEquals(type.identifier, identifier)
            assertEquals(type.width, 1.25f)
            assertEquals(type.height, 2.5f)
            val entity = requireNotNull(type.build(session, Vec3d.EMPTY, EntityRotation.EMPTY, null, UUID.randomUUID(), session.version.versionId))
            assertTrue(entity is LivingEntity)
            assertEquals(FabricRemoteRegistrySync.state(session)?.entityTypes?.get(identifier), 250)
        } finally {
            definition.close()
            provider.close()
        }
        assertNull(FabricRemoteRegistrySync.state(session))
        assertTrue("test:fabric-api" !in ConfigurationPayloadHandlers.owners())
    }

    fun `modern custom payload preserves the protocol byte array envelope`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val payload = byteArrayOf(0x01, 0x02, 0x7F)
        val packet = ChannelC2SP(ResourceLocation.of("test:payload"), payload)
        val output = PlayOutByteBuffer(session)

        packet.write(output)

        val input = PlayInByteBuffer(output.toArray(), session)
        assertEquals(input.readResourceLocation(), packet.channel)
        assertEquals(input.readByteArray().toList(), payload.toList())
        assertTrue(input.readRemaining().isEmpty())
    }

    fun `raw custom payload writes the packet remainder`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val payload = byteArrayOf(0x01, 0x02, 0x7F)
        val packet = ChannelC2SP(ResourceLocation.of("test:payload"), payload, rawData = true)
        val output = PlayOutByteBuffer(session)

        packet.write(output)

        val input = PlayInByteBuffer(output.toArray(), session)
        assertEquals(input.readResourceLocation(), packet.channel)
        assertEquals(input.readRemaining().toList(), payload.toList())
    }

    private fun directEntityRegistry(identifier: ResourceLocation, rawId: Int): ByteArray = OutByteBuffer().apply {
        writeVarInt(1)
        writeString("")
        writeVarInt(1)
        writeString("entity_type")
        writeVarInt(1)
        writeString(identifier.namespace)
        writeVarInt(1)
        writeVarInt(rawId)
        writeVarInt(1)
        writeString(identifier.path)
    }.toArray()

}
