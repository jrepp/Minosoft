/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.packets.s2c.play.container

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineLayout
import de.bixilon.minosoft.data.container.machine.MachineSlot
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

class ContainerCursorIntegrationTest {
    private fun stone(session: PlaySession,count: Int=1)=ItemStack(requireNotNull(session.registries.item[ResourceLocation.of("minecraft:stone")]),count)
    private fun menu(session: PlaySession): MachineContainer {
        val layout=MachineLayout(1,listOf(MachineSlot(0,50,31)))
        return MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:cursor"),layout),null,3,layout).also {session.player.items.containers[3]=it;session.player.items.opened=it}
    }
    private fun slot(session: PlaySession,window: Int,index: Int,stack: ItemStack?,revision: Int=0): ContainerItemS2CP {
        val bytes=PlayOutByteBuffer(session).apply {writeByte(window);writeVarInt(revision);writeShort(index);writeItemStack(stack)}.toArray()
        return ContainerItemS2CP(PlayInByteBuffer(bytes,session))
    }
    @Test fun `global cursor correction replaces and clears the active carried stack without resetting menu revision`() {
        IT.VERSION;val session=createSession(version="1.20.4");val container=menu(session);container.serverRevision=73
        val inventory=session.player.items.inventory;inventory.floating=stone(session,2)
        val correction=slot(session,-1,-1,stone(session,7));assertEquals(correction.containerId,-1);correction.handle(session)
        assertEquals(container.floating?.count,7);assertEquals(container.serverRevision,73);assertEquals(inventory.floating?.count,2)
        slot(session,-1,-1,null).handle(session);assertNull(container.floating);assertEquals(container.serverRevision,73)
        session.player.items.opened=null;slot(session,-1,-1,null).handle(session);assertNull(inventory.floating)
        expectThrows(IllegalArgumentException::class.java){slot(session,-1,0,stone(session)).handle(session)};assertNull(inventory.floating)
    }
    @Test fun `modern full snapshots clear an explicitly empty carried stack and retain nonempty corrections`() {
        IT.VERSION;val session=createSession(version="1.20.4");val container=menu(session);container.floating=stone(session,8);container.items[0]=stone(session)
        fun snapshot(stack: ItemStack?,revision: Int) {
            val bytes=PlayOutByteBuffer(session).apply {writeByte(3);writeVarInt(revision);writeVarInt(37);repeat(37){writeItemStack(null)};writeItemStack(stack)}.toArray()
            ContainerItemsS2CP(PlayInByteBuffer(bytes,session)).handle(session)
        }
        snapshot(null,11);assertNull(container.floating);assertTrue(container.items.slots.isEmpty());assertEquals(container.serverRevision,11)
        snapshot(stone(session,4),12);assertEquals(container.floating?.count,4);assertEquals(container.serverRevision,12)
    }
    @Test fun `legacy snapshots without a carried field preserve the cursor`() {
        IT.VERSION;val session=createSession(version="1.16.5");val container=menu(session);val cursor=stone(session,5);container.floating=cursor
        val bytes=PlayOutByteBuffer(session).apply {writeByte(3);writeShort(37);repeat(37){writeItemStack(null)}}.toArray()
        ContainerItemsS2CP(PlayInByteBuffer(bytes,session)).handle(session);assertSame(container.floating,cursor)
    }
    @Test fun `direct player inventory updates translate raw hotbar armor and offhand indices without changing cursor or revision`() {
        IT.VERSION;val session=createSession(version="1.20.4");val inventory=session.player.items.inventory;inventory.serverRevision=52
        val container=menu(session);container.floating=stone(session,9)
        val mappings=mapOf(0 to 36,8 to 44,9 to 9,35 to 35,36 to 8,39 to 5,40 to 45)
        for((raw,native) in mappings){slot(session,-2,raw,stone(session)).handle(session);assertEquals(inventory.items[native]?.item?.identifier,ResourceLocation.of("minecraft:stone"))}
        assertEquals(inventory.serverRevision,52);assertEquals(container.floating?.count,9);assertEquals(inventory.items.slots.size,mappings.size)
        expectThrows(IllegalArgumentException::class.java){slot(session,-2,41,stone(session)).handle(session)};assertEquals(inventory.items.slots.size,mappings.size)
        slot(session,-2,0,null).handle(session);assertNull(inventory.items[36])
    }
}
