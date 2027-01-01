/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.DataProvider
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class NeoForgeFactoryIntegrationTest {
    @DataProvider(name = "factories")
    fun factories(): Array<Array<String>> = listOf("basic", "advanced", "elite", "ultimate").flatMap { tier ->
        listOf("smelting", "enriching", "crushing", "compressing", "combining", "purifying", "injecting", "infusing", "sawing").map { arrayOf("mekanism:${tier}_${it}_factory") }
    }.toTypedArray()

    @Test(dataProvider = "factories")
    fun `all original factory layouts and seeded source packets normalize without losing parallel lanes`(name: String) {
        val fixtures = Path.of(System.getenv("MINOSOFT_FACTORY_FIXTURES") ?: throw SkipException("Set original factory menu fixtures"))
        val manifest = ObjectMapper().readTree(Files.readString(fixtures.resolve("manifest.json")))
        assertEquals(manifest["sourceSha256"].asText(), "f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32")
        assertEquals(manifest["sortingInteraction"].asInt(), 8)
        val source = manifest["factories"].single { it["block"].asText() == name }
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned pack")))
        val id = ResourceLocation.of(name)
        val chemical = listOf("compressing", "purifying", "injecting", "infusing").any { name.contains("_${it}_") }
        val extra = chemical || name.contains("_combining_")
        val errors = listOf("not_enough_energy", "not_enough_input") +
            (if (extra) listOf("not_enough_secondary_input") else emptyList()) + "not_enough_output_space" +
            (if (name.contains("_sawing_")) listOf("not_enough_secondary_output_space") else emptyList()) + "input_does_not_produce_output"
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        SessionContentBridge.register("test:factory-content", target.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[id]).states.default
            val adapter = NeoForgeMachineAdapter(target.catalog)
            adapter.register("test:factory-menu").use {
                val opening = OutByteBuffer().apply {
                    writeVarInt(1); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue("mekanism:factory"))
                    writeByte(8); writeShort(7); writeBareByteArray("Factory".encodeToByteArray()); writeVarInt(8); writeLong(4L)
                }.toArray()
                ClientPayloadChannels.dispatch(session, ResourceLocation.of("neoforge:advanced_open_screen"), opening)
                val container = session.player.items.opened as MachineContainer
                assertFalse(container.toggleSorting(), "Commands wait for synchronized source state")
                val sourceSlots = source["slots"].map { it }.filter { !it["player"].asBoolean() }
                assertEquals(container.layout.machineSlots, sourceSlots.size)
                for (slot in container.layout.visibleSlots) {
                    val expected = sourceSlots.single { it["index"].asInt() == slot.id }
                    assertEquals(slot.x, expected["x"].asInt())
                    assertEquals(slot.y, expected["y"].asInt() + 18)
                    assertEquals(slot.insertable, expected["inventorySlot"].asText() != "OutputInventorySlot")
                    assertNotNull(container.getSlotType(slot.id))
                }
                assertNull(container.getSlotType(0)); assertNull(container.getSlotType(1))
                val channel = ResourceLocation.of("mekanism:update_container")
                for (phase in listOf("initial", "seeded")) {
                    val receipt = source[phase]
                    val bytes = Files.readAllBytes(fixtures.resolve(receipt["file"].asText()))
                    assertEquals(bytes.size, receipt["bytes"].asInt())
                    assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), receipt["sha256"].asText())
                    ClientPayloadChannels.dispatch(session, channel, bytes)
                    val state = container.machineState.snapshot
                    assertEquals(state.processes.size, source["processes"].asInt())
                    state.processes.forEachIndexed { index, operation ->
                        assertEquals(operation.id, "process_$index")
                        assertEquals(operation.progress.value, (if (phase == "seeded") index + 1L else 0L).toBigInteger())
                        assertTrue(operation.progress.capacity.signum() > 0)
                        if (phase == "seeded") assertEquals(operation.issues, setOf(errors[index % errors.size]))
                    }
                    if (phase == "seeded") {
                        assertEquals(state.energy?.value, 12_345_678L.toBigInteger())
                        assertEquals(state.sortingEnabled, true)
                    }
                }
                if (chemical) {
                    val gas = !name.contains("_infusing_")
                    val capacity = (if (gas) 210L else 1000L) * source["processes"].asInt()
                    val resource = target.catalog.registries.getValue(if (gas) "mekanism:gas" else "mekanism:infuse_type").getValue(if (gas) "mekanism:oxygen" else "mekanism:redstone")
                    val fill = OutByteBuffer().apply {
                        writeByte(1); writeVarInt(1); writeVarInt(if (gas) 10 else 11); writeShort(3)
                        writeByte(1); writeVarInt(resource); writeVarLong(capacity)
                    }.toArray()
                    ClientPayloadChannels.dispatch(session, channel, fill)
                    assertEquals(container.machineState.snapshot.chemicals.single().amount, capacity)
                    val filled = container.machineState.snapshot
                    val overflow = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(5); writeShort(3); writeVarLong(capacity + 1) }.toArray()
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, channel, overflow) }
                    assertEquals(container.machineState.snapshot, filled)
                }
                val network = session.connection as TestNetwork
                network.active = true
                while (network.take() != null) { /* setup */ }
                val beforeCommand = container.machineState.snapshot
                assertTrue(container.toggleSorting())
                val command = network.take() as ChannelC2SP
                assertEquals(command.channel.toString(), "mekanism:gui_interact")
                assertEquals(command.data, byteArrayOf(2, 8, 0, 0, 0, 0, 0, 0, 0, 4, 0))
                assertEquals(container.machineState.snapshot, beforeCommand, "Source ACK controls sorting state")
                session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[ResourceLocation.of("mekanism:energized_smelter")]).states.default
                assertFalse(container.toggleSorting())
                assertFalse(container.cycleRedstone())
                assertNull(network.take())
                session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[id]).states.default
                val accepted = container.machineState.snapshot
                val progressIndex = if (chemical) 8 else 7
                val invalid = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(4); writeShort(progressIndex); writeVarInt(Int.MAX_VALUE) }.toArray()
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, channel, invalid) }
                assertEquals(container.machineState.snapshot, accepted)
                val valid = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(4); writeShort(progressIndex); writeVarInt(2) }.toArray()
                ClientPayloadChannels.dispatch(session, channel, valid)
                assertEquals(container.machineState.snapshot.processes.first().progress.value, 2L.toBigInteger())
                assertEquals(container.machineState.snapshot.processes.drop(1), accepted.processes.drop(1))
            }
            assertNull(session.player.items.opened)
            assertTrue(adapter.snapshot().isEmpty())
        }
    }
}
