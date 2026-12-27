/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.protocol.packets.s2c.play.container

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.types.MerchantContainer
import de.bixilon.minosoft.data.registries.item.MinecraftItems
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test(groups = ["packet"])
class ContainerItemS2CPTest {

    private fun PlaySession.coal(count: Int) = ItemStack(registries.item[MinecraftItems.COAL]!!, count)

    private fun PlaySession.open(): MerchantContainer {
        val container = MerchantContainer(this, registries.containerType[MerchantContainer]!!, null, 7)
        player.items.containers[7] = container
        player.items.opened = container
        return container
    }

    private fun PlaySession.item(container: Int, slot: Int, stack: ItemStack?) {
        val out = PlayOutByteBuffer(this).apply { writeByte(container); writeVarInt(3); writeShort(slot); writeItemStack(stack) }
        ContainerItemS2CP(PlayInByteBuffer(out.toArray(), this)).handle(this)
    }

    fun `held item goes to the open container`() {
        val session = createSession()
        val container = session.open()
        session.item(-1, -1, session.coal(4))
        assertEquals(container.floating, session.coal(4))
        assertNull(session.player.items.inventory.floating)
        session.item(-1, -1, null)
        assertNull(container.floating)
    }

    fun `held item without an open container`() {
        val session = createSession()
        session.item(-1, -1, session.coal(4))
        assertEquals(session.player.items.inventory.floating, session.coal(4))
    }

    fun `normal slot`() {
        val session = createSession()
        val container = session.open()
        session.item(7, 5, session.coal(2))
        assertEquals(container.items[5], session.coal(2))
        assertEquals(container.serverRevision, 3)
        assertNull(container.floating)
    }

    fun `refresh with an empty hand clears the held item`() {
        val session = createSession()
        val container = session.open()
        container.floating = session.coal(1)
        val out = PlayOutByteBuffer(session).apply { writeByte(7); writeVarInt(4); writeVarInt(1); writeItemStack(session.coal(9)); writeItemStack(null) }
        ContainerItemsS2CP(PlayInByteBuffer(out.toArray(), session)).handle(session)
        assertEquals(container.items[0], session.coal(9))
        assertNull(container.floating)
    }
}
