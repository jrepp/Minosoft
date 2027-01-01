/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.network.session.play.channel

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.fabric.FabricClientPayloadChannels
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.protocol.network.session.play.channel.play.PlayChannelManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["modding"])
class ClientPayloadChannelsIntegrationTest {
    fun `Fabric and native callbacks share neutral dispatch with independent copies and cleanup`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val dispatcher = PlayChannelManager(session)
        val channel = ResourceLocation.of("test:shared-play")
        val observed = mutableListOf<Int>()
        val first = FabricClientPayloadChannels.register("test:fabric", channel) {
            val bytes = it.copyPayload()
            observed += bytes[0].toInt()
            bytes[0] = 99
        }
        val second = ClientPayloadChannels.register("test:native", channel) { observed += it.copyPayload()[0].toInt() }
        try {
            dispatcher.handle(channel, byteArrayOf(7))
            assertEquals(observed, listOf(7, 7))
            first.close()
            dispatcher.handle(channel, byteArrayOf(8))
            assertEquals(observed, listOf(7, 7, 8))
        } finally {
            first.close()
            second.close()
        }
        assertTrue(channel !in ClientPayloadChannels.registrations())
        assertTrue(channel !in FabricClientPayloadChannels.registrations())
    }
}
