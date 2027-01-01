/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.item.ItemModeControls
import de.bixilon.minosoft.modding.runtime.content.ContentItem
import de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

class MekanismConfiguratorIntegrationTest {
    @Test fun `shared item mode handles send exact source requests without predicting and retire by identity`() {
        IT.VERSION
        val session=createSession(version="1.20.4")
        val network=session.connection as TestNetwork;network.active=true
        val item=ContentItem(MekanismConfiguratorModes.item)
        var ready=false
        val registration=MekanismConfiguratorModes.register("test:configurator") { ready }
        try {
            expectThrows(IllegalArgumentException::class.java) { MekanismConfiguratorModes.register("test:duplicate") { true } }
            for (hand in Hands.VALUES) {
                ready=false
                val stack=ItemStack(item)
                session.player.items.inventory[hand]=stack
                assertNull(ItemModeControls.open(session,hand))
                ready=true
                val handle=requireNotNull(ItemModeControls.open(session,hand))
                assertEquals(handle.snapshot()?.current,MekanismConfiguratorModes.modes[0].id)
                while (network.take()!=null) { }
                for (index in 0..10) {
                    assertTrue(handle.select(MekanismConfiguratorModes.modes[index].id))
                    val packet=network.take() as ChannelC2SP
                    assertEquals(packet.channel.toString(),"mekanism:radial_mode");assertTrue(packet.rawData)
                    assertEquals(packet.data,MekanismConfiguratorModes.encode(hand,index))
                    assertEquals(handle.snapshot()?.current,MekanismConfiguratorModes.modes[0].id)
                }
                assertFalse(handle.select(ResourceLocation.of("test:unknown")));assertNull(network.take())
                session.player.items.inventory[hand]=stack.copy(nbt=NbtProperty(mapOf("neoforge:attachments" to mapOf("mekanism:configurator_mode" to 6))))
                assertNull(handle.snapshot());assertFalse(handle.select(MekanismConfiguratorModes.modes[1].id))
                val refreshed=requireNotNull(ItemModeControls.open(session,hand))
                assertEquals(refreshed.snapshot()?.current,MekanismConfiguratorModes.modes[6].id)
                network.active=false;assertFalse(refreshed.select(MekanismConfiguratorModes.modes[0].id));network.active=true
                ready=false;assertNull(refreshed.snapshot());assertFalse(refreshed.select(MekanismConfiguratorModes.modes[0].id));ready=true
            }
            val stale=requireNotNull(ItemModeControls.open(session,Hands.OFF))
            registration.close();registration.close()
            assertNull(stale.snapshot());assertFalse(stale.select(MekanismConfiguratorModes.modes[0].id))
            MekanismConfiguratorModes.register("test:replacement") { true }.use {
                assertFalse(stale.select(MekanismConfiguratorModes.modes[0].id))
                assertNotNull(ItemModeControls.open(session,Hands.OFF))
            }
            assertNull(ItemModeControls.open(session,Hands.OFF));assertNull(network.take())
        } finally { registration.close() }
    }
}
