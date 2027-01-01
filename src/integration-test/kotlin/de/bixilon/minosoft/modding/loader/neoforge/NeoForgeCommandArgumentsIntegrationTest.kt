/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.commands.parser.factory.ExternalArgumentDecoders
import de.bixilon.minosoft.commands.util.CommandReader
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.packets.s2c.play.chat.CommandsS2CP
import de.bixilon.minosoft.protocol.packets.s2c.play.recipes.RecipesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["modding", "neoforge"])
class NeoForgeCommandArgumentsIntegrationTest {
    fun `external argument decodes without consuming the next node and unload removes only its owner`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val type = ResourceLocation.of("neoforge:modid")
        session.registries.argumentType.addItem(type, 53)
        val bytes = OutByteBuffer().apply {
            writeVarInt(3)
            writeByte(0); writeVarInt(1); writeVarInt(1)
            writeByte(1); writeVarInt(1); writeVarInt(2); writeString("forge")
            writeByte(6); writeVarInt(0); writeString("mod"); writeVarInt(53)
            writeVarInt(0)
            writeByte(79)
        }.toArray()
        val registration = NeoForgeCommandArguments.register("test:commands")
        try {
            assertTrue(runCatching { NeoForgeCommandArguments.register("test:commands") }.exceptionOrNull() is IllegalArgumentException)
            val buffer = PlayInByteBuffer(bytes, session)
            assertEquals(CommandsS2CP(buffer).nodes.size, 3)
            assertEquals(buffer.readUnsignedByte(), 79)
            val decoder = requireNotNull(ExternalArgumentDecoders.registry.decode(type, PlayInByteBuffer(byteArrayOf(), session)))
            assertEquals(decoder.parse(CommandReader("mekanism next")), "mekanism")
            val unsupported = ResourceLocation.of("neoforge:enum")
            val enumBytes = OutByteBuffer().apply { writeString("net.neoforged.fml.config.ModConfig\$Type"); writeByte(79) }.toArray()
            val enumBuffer = PlayInByteBuffer(enumBytes, session)
            val choices = requireNotNull(ExternalArgumentDecoders.registry.decode(unsupported, enumBuffer))
            assertEquals(enumBuffer.readUnsignedByte(), 79)
            assertEquals(choices.parse(CommandReader("SERVER")), "SERVER")
            assertTrue(runCatching { choices.parse(CommandReader("server")) }.isFailure)
            val unknown = OutByteBuffer().apply { writeString("arbitrary.RemoteClass") }.toArray()
            assertTrue(runCatching { ExternalArgumentDecoders.registry.decode(unsupported, PlayInByteBuffer(unknown, session)) }.exceptionOrNull() is IllegalArgumentException)
        } finally {
            registration.close()
            registration.close()
        }
        assertNull(ExternalArgumentDecoders.registry.decode(type, PlayInByteBuffer(byteArrayOf(), session)))
        NeoForgeCommandArguments.register("test:commands").use {
            registration.close()
            assertTrue(ExternalArgumentDecoders.registry.decode(type, PlayInByteBuffer(byteArrayOf(), session)) != null)
        }
    }

    fun `unsupported unframed recipe fails at its header before touching the body`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val bytes = OutByteBuffer().apply {
            writeVarInt(1); writeString("test:unknown"); writeString("test:recipe"); writeByte(79)
        }.toArray()
        val buffer = PlayInByteBuffer(bytes, session)
        val failure = runCatching { RecipesS2CP(buffer) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException && failure.message.orEmpty().contains("test:unknown"))
        assertEquals(buffer.readUnsignedByte(), 79)
    }
}
