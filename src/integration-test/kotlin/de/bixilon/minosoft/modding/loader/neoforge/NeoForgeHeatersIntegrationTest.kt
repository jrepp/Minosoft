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

class NeoForgeHeatersIntegrationTest {
    private val root: Path get() = Path.of(System.getenv("MINOSOFT_HEATER_FIXTURES") ?: throw SkipException("Set original heater fixtures"))
    private fun records() = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["heaters"].toList().also { assertEquals(it.size, 2) }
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
        SessionContentBridge.register("test:heater-content", pack.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 0, 0)] = requireNotNull(session.registries.block[id]).states.default
            val opening = OutByteBuffer().apply {
                writeVarInt(1); writeVarInt(pack.catalog.registries.getValue("minecraft:menu").getValue(id.toString()))
                writeByte(8); writeShort(6); writeBareByteArray("Heater".encodeToByteArray()); writeVarInt(8); writeLong(0L)
            }.toArray()
            lateinit var container: MachineContainer
            NeoForgeMachineAdapter(pack.catalog).register("test:heater-menus").use {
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
    @Test fun `original heaters retain independent fuel heat electric demand and exact slot upgrade schemas`() {
        for (record in records()) withMachine(record) { container, _ ->
            val electric = container.canControlEnergyDemand
            assertEquals(container.canControlRedstone, electric)
            assertNull(container.portControl)
            assertEquals(container.layout.machineSlots, if (electric) 3 else 1)
            assertEquals(container.layout.visibleSlots.single().id, if (electric) 2 else 0)
            assertEquals(record["slots"].size(), container.layout.machineSlots + 36)
            assertEquals(record["properties"].size(), if (electric) 12 else 8)
            deliver(container, record["initial"])
            assertNull(container.machineState.snapshot.progress)
            if (!electric) assertEquals(container.machineState.snapshot.fuel, MachineGaugeState(0, 0))
            deliver(container, record["seeded"])
            val state = container.machineState.snapshot
            assertEquals(state.thermal!!.temperatureKelvin, 123.4567, .000001)
            assertEquals(state.thermal!!.transferKelvinPerTick, -1.25)
            assertEquals(state.thermal!!.environmentKelvinPerTick, 2.5)
            assertNull(state.progress)
            if (electric) {
                assertNull(state.fuel)
                assertEquals(state.energy!!.value, BigInteger("12345678"))
                assertEquals(state.energyConsumptionPerTick, BigInteger("70000"))
                assertEquals(state.energyDemand!!.value, BigInteger("1000000"))
                val upgrades = requireNotNull(container.upgradeControl)
                assertTrue(upgrades.open(container))
                deliver(container, record["upgrades"]["combined"])
                val entries = container.machineState.snapshot.upgrades!!.entries
                assertEquals(entries.single().id.toString(), "mekanism:muffling")
                assertEquals(entries.single().maximum, 1)
            } else {
                assertNull(container.upgradeControl)
                assertNull(state.energy)
                assertEquals(state.fuel, MachineGaugeState(100, 1600))
            }
            val accepted = container.machineState.snapshot
            val bad = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(2); writeShort(if (electric) 4 else 3); writeDouble(0.0) }.toArray()
            expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(container.session, ResourceLocation.of("mekanism:update_container"), bad) }
            assertSame(container.machineState.snapshot, accepted)
        }
    }
    @Test fun `original demand payloads preserve zero tiny fractional and unsigned maximum without optimistic mutation`() {
        val record = records().single { it["block"].asText().endsWith(":resistive_heater") }
        withMachine(record) { container, network ->
            deliver(container, record["seeded"])
            while (network.take() != null) { }
            val maximum = BigInteger("184467440737095516159999")
            for (sample in record["demands"]) {
                val amount = BigDecimal(sample["value"].asText()).movePointRight(4).toBigIntegerExact()
                val accepted = container.machineState.snapshot
                assertTrue(container.setEnergyDemand(amount))
                val sent = network.take() as ChannelC2SP
                assertEquals(sent.channel.toString(), "mekanism:set_energy")
                assertEquals(sent.data, packet(sample["command"]))
                assertSame(container.machineState.snapshot, accepted)
                deliver(container, sample["packet"])
                val state = container.machineState.snapshot
                assertEquals(state.energyDemand!!.value, amount)
                assertEquals(state.energy!!.capacity, amount.multiply(BigInteger.valueOf(400)).min(maximum))
                assertEquals(state.energyDemand!!.parse(sample["value"].asText(), 4), amount)
                if (amount.signum() == 0) { assertEquals(state.energy!!.value, BigInteger.ZERO); assertEquals(state.energy!!.progress, 0f) }
            }
            for (invalid in listOf(BigInteger.valueOf(-1), maximum + BigInteger.ONE)) assertFalse(container.setEnergyDemand(invalid))
            assertNull(network.take())
            val demand = container.machineState.snapshot.energyDemand!!
            for (invalid in listOf("", "-1", "1e3", "0.00001", "1.", "NaN", "18446744073709551616", "9".repeat(100))) assertNull(demand.parse(invalid, 4), invalid)
            val accepted = container.machineState.snapshot
            val bad = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(15); writeShort(6); writeByte(0); writeShort(0) }.toArray()
            expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(container.session, ResourceLocation.of("mekanism:update_container"), bad) }
            assertSame(container.machineState.snapshot, accepted)
            network.active = false
            assertFalse(container.setEnergyDemand(BigInteger.ZERO))
        }
    }
    @Test fun `known zero gauges preserve invalid progress rejection and render finite geometry`() {
        assertEquals(MachineGaugeState(0, 0).progress, 0f)
        expectThrows(IllegalArgumentException::class.java) { MachineGaugeState(1, 0) }
        expectThrows(IllegalArgumentException::class.java) { MachineScreenSnapshot(1, progress = MachineGaugeState(0, 0)) }
        expectThrows(IllegalArgumentException::class.java) { MachineProcessState("work", MachineGaugeState(0, 0)) }
        val gui = de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create()
        val gauge = de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement(gui, de.bixilon.kmath.vec.vec2.f.Vec2f(144f, 5f), maximum = BigInteger.ZERO)
        gauge.forceSilentApply()
        assertEquals(gauge.maximum, BigInteger.ZERO)
        val full = gauge.javaClass.getDeclaredField("full").apply { isAccessible = true }.get(gauge) as de.bixilon.minosoft.gui.rendering.gui.elements.Element
        assertEquals(full.size.x, 0f); assertTrue(full.size.y.isFinite())
        gauge.onClose()
    }
    @Test fun `native heater screens keep zero storage slots and draft across unrelated thermal updates`() {
        for (record in records()) withMachine(record) { container, _ ->
            deliver(container, record["seeded"])
            val gui = de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482.01f, 279.51f))
            gui::session.forceSet(container.session); gui.context::session.forceSet(container.session)
            gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue())
            gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply { load() }); gui.resolutionUpdate = false
            if (container.canControlEnergyDemand) {
                val panel = de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineEnergyDemandPanel(gui, container)
                panel.update()
                val input = panel.javaClass.getDeclaredField("input").apply { isAccessible = true }.get(panel) as de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
                input.value = "99.1234"
                deliver(container, record["seeded"]); panel.update()
                assertEquals(input.value, "99.1234", "Thermal refresh must preserve the edited draft")
                deliver(container, record["demands"][0]["packet"]); panel.update()
                assertEquals(BigDecimal(input.value).signum(), 0)
                panel.onClose()
            }
            val screen = de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineContainerScreen(gui, container)
            val mesh = de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement(screen)
            try {
                screen.tick(); mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
                val layout = container.layout
                val center = (screen.size - de.bixilon.kmath.vec.vec2.f.Vec2f(layout.panelWidth.toFloat(), layout.panelHeight.toFloat())) / 2f
                val origin = de.bixilon.kmath.vec.vec2.f.Vec2f(maxOf(center.x, 152f), center.y)
                for (slot in layout.visibleSlots) {
                    val hit = requireNotNull(screen.getAt(origin + de.bixilon.kmath.vec.vec2.f.Vec2f(slot.x + 8f, slot.y + 8f)))
                    val items = hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement
                    assertEquals(requireNotNull(items.getAt(hit.second)).first.slotId, slot.id)
                }
                if (container.canControlEnergyDemand) {
                    val hit = requireNotNull(screen.getAt(origin + de.bixilon.kmath.vec.vec2.f.Vec2f(20f, layout.inventoryY - 20f)))
                    assertEquals((hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement).maximum, BigInteger.ZERO)
                }
                assertTrue(screen.cache.data.size > 1000)
            } finally { mesh.unload() }
        }
    }

}
