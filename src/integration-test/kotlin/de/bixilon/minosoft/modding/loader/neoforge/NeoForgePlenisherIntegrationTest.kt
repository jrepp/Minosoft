/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class NeoForgePlenisherIntegrationTest {
    private val root: Path get() = Path.of(System.getenv("MINOSOFT_PLENISHER_FIXTURES") ?: throw SkipException("Set original plenisher fixtures"))
    private fun record() = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["plenisher"]
    private fun packet(receipt: JsonNode): ByteArray {
        val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()))
        assertEquals(bytes.size, receipt["bytes"].asInt())
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), receipt["sha256"].asText())
        return bytes
    }
    private fun withMachine(record: JsonNode, run: (MachineContainer, TestNetwork) -> Unit) {
        val pack = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact pack")))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val network = session.connection as TestNetwork
        network.active = true
        val id = ResourceLocation.of(record["block"].asText())
        SessionContentBridge.register("test:plenisher-content", pack.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 0, 0)] = requireNotNull(session.registries.block[id]).states.default
            val opening = OutByteBuffer().apply {
                writeVarInt(1); writeVarInt(pack.catalog.registries.getValue("minecraft:menu").getValue(id.toString()))
                writeByte(8); writeShort(6); writeBareByteArray("Pump__".encodeToByteArray()); writeVarInt(8); writeLong(0L)
            }.toArray()
            lateinit var container: MachineContainer
            NeoForgeMachineAdapter(pack.catalog).register("test:plenisher-menus").use {
                assertTrue(ClientPayloadChannels.dispatch(session, ResourceLocation.of("neoforge:advanced_open_screen"), opening))
                container = session.player.items.opened as MachineContainer
                assertFalse(container.setEnergyDemand(BigInteger.ZERO))
                run(container, network)
            }
            assertNull(session.player.items.opened)
            assertFalse(container.setEnergyDemand(BigInteger.ZERO))
            assertFalse(container.cycleRedstone())
        }
    }
    private fun deliver(container: MachineContainer, receipt: JsonNode) {
        assertTrue(ClientPayloadChannels.dispatch(container.session, ResourceLocation.of("mekanism:update_container"), packet(receipt)))
    }
    @Test fun `original plenisher separates completed discovery from energy using maintenance and reset`() {
        val record = record()
        withMachine(record) { container, network ->
            assertEquals(container.layout.machineSlots, 5)
            assertEquals(container.layout.visibleSlots.map { it.id }, listOf(2, 3, 4))
            assertFalse(container.layout.visibleSlots.single { it.id == 3 }.insertable)
            assertEquals(record["slots"].size(), 41); assertEquals(record["properties"].size(), 10)
            assertNull(container.portControl); assertTrue(container.canControlRedstone)
            deliver(container, record["initial"])
            var state = container.machineState.snapshot
            assertNull(state.progress); assertNull(state.resourceTarget)
            assertEquals(state.tanks.single(), MachineTankState("input", null, 0, 10000))
            assertEquals(state.scanComplete, false); assertEquals(state.operating, false)
            deliver(container, record["seeded"])
            state = container.machineState.snapshot
            assertEquals(state.energy!!.value, BigInteger("12345678"))
            assertEquals(state.tanks.single(), MachineTankState("input", ResourceLocation.of("minecraft:water"), 321, 10000))
            assertEquals(state.scanComplete, false); assertEquals(state.operating, true)
            assertEquals(state.energyConsumptionPerTick, BigInteger("1000000"))
            deliver(container, record["finished"])
            state = container.machineState.snapshot
            assertEquals(state.scanComplete, true); assertEquals(state.operating, false)
            assertEquals(state.energyConsumptionPerTick, BigInteger.ZERO)
            deliver(container, record["lava"])
            state = container.machineState.snapshot
            assertEquals(state.scanComplete, true); assertEquals(state.operating, true)
            assertEquals(state.tanks.single().fluid.toString(), "minecraft:lava")
            assertEquals(state.tanks.single().amount, 1234L)
            deliver(container, record["reset"])
            state = container.machineState.snapshot
            assertEquals(state.scanComplete, false); assertEquals(state.tanks.single().amount, 1234L)
            while (network.take() != null) { }
            assertTrue(container.upgradeControl!!.open(container))
            deliver(container, record["upgrades"]["combined"])
            val entries = container.machineState.snapshot.upgrades!!.entries
            assertEquals(entries.map { it.id.path }, listOf("speed", "energy"))
            assertEquals(entries.map { it.maximum }, listOf(8, 8))
            assertEquals(entries.map { it.installed }, listOf(1, 2))
            val accepted = container.machineState.snapshot
            assertFalse(container.upgradeControl!!.remove(container, ResourceLocation.of("mekanism:filter"), false))
            assertFalse(container.upgradeControl!!.remove(container, ResourceLocation.of("mekanism:muffling"), false))
            assertTrue(container.upgradeControl!!.remove(container, ResourceLocation.of("mekanism:speed"), false))
            assertSame(container.machineState.snapshot, accepted)
        }
    }
    @Test fun `oversized buffers invalid activity and malformed source updates retain accepted plenisher state`() {
        withMachine(record()) { container, _ ->
            deliver(container, record()["seeded"])
            val accepted = container.machineState.snapshot
            val invalid = listOf(
                OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(4); writeShort(3); writeVarInt(10001) }.toArray(),
                OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(0); writeShort(9); writeByte(2) }.toArray(),
                OutByteBuffer().apply { writeByte(1); writeVarInt(2); repeat(2) { writeVarInt(4); writeShort(2); writeVarInt(0) } }.toArray(),
                OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(0); writeShort(8); writeByte(2) }.toArray(),
                packet(record()["seeded"]) + byteArrayOf(0)
            )
            for (bytes in invalid) {
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(container.session, ResourceLocation.of("mekanism:update_container"), bytes) }
                assertSame(container.machineState.snapshot, accepted)
            }
            deliver(container, record()["finished"])
            assertEquals(container.machineState.snapshot.tanks.single().amount, 321L)
            assertEquals(container.machineState.snapshot.scanComplete, true)
        }
    }
    @Test fun `native plenisher screen keeps all slots and scan and activity readings visible`() {
        for (record in listOf(record())) withMachine(record) { container, _ ->
            deliver(container, record["seeded"])
            val gui = de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482.01f, 279.51f))
            gui::session.forceSet(container.session); gui.context::session.forceSet(container.session)
            gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue())
            gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply { load() }); gui.resolutionUpdate = false
            val screen = de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineContainerScreen(gui, container)
            val mesh = de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement(screen)
            try {
                screen.tick(); mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
                val consumption = screen.javaClass.getDeclaredField("maximumOutputText").apply { isAccessible = true }.get(screen) as de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
                assertTrue(consumption.text.toString().contains("Using 100 J/t"))
                val environment = screen.javaClass.getDeclaredField("environment").apply { isAccessible = true }.get(screen)
                val scanText = environment.javaClass.getDeclaredField("scanText").apply { isAccessible = true }.get(environment) as de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
                assertTrue(scanText.text.toString().contains("Search: exploring"))
                deliver(container, record["finished"]); screen.tick()
                assertTrue(scanText.text.toString().contains("Search: complete"))
                val layout = container.layout
                val center = (screen.size - de.bixilon.kmath.vec.vec2.f.Vec2f(layout.panelWidth.toFloat(), layout.panelHeight.toFloat())) / 2f
                val origin = de.bixilon.kmath.vec.vec2.f.Vec2f(maxOf(center.x, 152f), center.y)
                for (slot in layout.visibleSlots) {
                    val hit = requireNotNull(screen.getAt(origin + de.bixilon.kmath.vec.vec2.f.Vec2f(slot.x + 8f, slot.y + 8f)))
                    val items = hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement
                    assertEquals(requireNotNull(items.getAt(hit.second)).first.slotId, slot.id)
                }
                assertTrue(screen.cache.data.size > 1000)
            } finally { mesh.unload() }
        }
    }

}
