/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.types.MerchantContainer
import de.bixilon.minosoft.data.physics.PhysicsTestUtil.createPlayer
import de.bixilon.minosoft.data.registries.item.MinecraftItems
import de.bixilon.minosoft.input.interaction.InteractionTestUtil.lookAtPig
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertNoPacket
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertPacket
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.packets.c2s.play.TradeC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.block.BlockInteractC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.container.ContainerClickC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.interact.EntityAttackC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.interact.EntityEmptyInteractC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.player.SwingArmC2SP
import de.bixilon.minosoft.protocol.packets.s2c.play.world.VillagerTradesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["interaction"])
class WorldInteractionOperationsTest {

    private fun PlaySession.ask(operation: String, body: String = "{}"): JsonNode {
        val operations = DebugOperationRegistry()
        WorldInteractionOperations.register(operations) { this }
        return operations.find(operation).handler().handle(null, DebugJson.MAPPER.readTree(body)).toCompletableFuture().get().result()
    }

    private fun PlaySession.assertRefused(operation: String, body: String) {
        assertThrows(DebugOperationException::class.java) { ask(operation, body) }
        assertNoPacket()
    }

    private fun session() = createSession(1).also { createPlayer(it) }

    private fun PlaySession.pig(): Int {
        val pig = lookAtPig()
        pig.startInit() // gives it physics, as spawning does
        return world.entities.getId(pig)!!
    }

    /** Opens a merchant that sells one coal for two, and once for two and one, through the real packet. */
    private fun PlaySession.merchant(): MerchantContainer {
        val coal = registries.item[MinecraftItems.COAL]!!
        val container = MerchantContainer(this, registries.containerType[MerchantContainer]!!, null, 7)
        player.items.containers[7] = container
        player.items.opened = container
        val out = PlayOutByteBuffer(this).apply {
            writeVarInt(7)
            writeVarInt(2)
            for (second in listOf(null, ItemStack(coal, 1))) {
                writeItemStack(ItemStack(coal, 2)); writeItemStack(ItemStack(coal, 1)); writeItemStack(second)
                writeBoolean(second != null) // sold out
                writeInt(3); writeInt(12); writeInt(1); writeInt(0); writeFloat(0.05f); writeInt(0)
            }
            writeVarInt(2); writeVarInt(10); writeBoolean(true); writeBoolean(true)
        }
        val buffer = PlayInByteBuffer(out.toArray(), this)
        val packet = VillagerTradesS2CP(buffer)
        assertEquals(buffer.offset, buffer.size)
        packet.handle(this)
        return container
    }

    fun useEntity() {
        val session = session()
        val pig = session.pig()
        assertEquals(session.ask("player.use-entity", """{"entityId": $pig}""")["type"].textValue(), "minecraft:pig")
        session.assertPacket(EntityInteractPositionC2SP::class.java)
        session.assertPacket(EntityEmptyInteractC2SP::class.java)
        session.assertPacket(SwingArmC2SP::class.java)
        session.assertNoPacket()
    }

    fun attackEntity() {
        val session = session()
        session.ask("player.attack-entity", """{"entityId": ${session.pig()}}""")
        session.assertPacket(EntityAttackC2SP::class.java)
    }

    fun refusesWhatIsNotThere() {
        val session = session()
        session.assertRefused("player.use-entity", """{"entityId": 12345}""")
        session.assertRefused("player.use-entity", "{}")
        session.assertRefused("player.use-block", """{"x": 100, "y": 0, "z": 0}""")
        session.assertRefused("player.use-block", """{"x": 0, "y": 0, "z": 0, "face": "sideways"}""")
        session.assertRefused("container.click", """{"slot": 1}""")
        session.assertRefused("merchant.select", """{"trade": 0}""")
        assertFalse(session.ask("container.sample")["open"].booleanValue())
    }

    fun useBlock() {
        val session = session()
        val at = session.player.physics.position
        val body = """{"x": ${at.x.toInt()}, "y": ${at.y.toInt()}, "z": ${at.z.toInt()}, "face": "north"}"""
        assertEquals(session.ask("player.use-block", body)["face"].textValue(), "north")
        val packet = session.assertPacket(BlockInteractC2SP::class.java)
        val cursor = packet.cursorPosition!!
        assertEquals(cursor.z, 0.0)
        assertEquals(cursor.y, 0.5)
    }

    fun listsEntities() {
        val session = session()
        val pig = session.pig()
        val found = session.ask("world.entities", """{"type": "minecraft:pig"}""")
        assertEquals(found["entities"].map { it["id"].intValue() }, listOf(pig))
        assertEquals(session.ask("world.entities", """{"type": "minecraft:cow"}""")["found"].intValue(), 0)
        session.assertRefused("world.entities", """{"radius": 1e9}""")
        session.assertRefused("world.entities", """{"limit": 0}""")
    }

    fun trade() {
        val session = session()
        session.merchant()
        val trades = session.ask("container.sample")["trades"]
        assertEquals(trades.size(), 2)
        assertEquals(trades[0]["first"]["count"].intValue(), 2)
        assertEquals(trades[0]["sold"]["item"].textValue(), "minecraft:coal")
        assertEquals(trades[0]["maxUses"].intValue(), 12)
        assertNull(trades[0]["second"])
        assertNotNull(trades[1]["second"])
        assertFalse(trades[1]["enabled"].booleanValue())

        session.ask("merchant.select", """{"trade": 1}""")
        assertEquals(session.assertPacket(TradeC2SP::class.java).id, 1)
        session.assertRefused("merchant.select", """{"trade": 2}""")

        session.ask("container.click", """{"slot": 2, "quick": true}""")
        val click = session.assertPacket(ContainerClickC2SP::class.java)
        assertEquals(Triple(click.containerId, click.slot, click.mode), Triple(7, 2, 1))
    }
}
