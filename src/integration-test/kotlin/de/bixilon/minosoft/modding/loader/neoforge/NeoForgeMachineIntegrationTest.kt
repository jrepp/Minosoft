/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineRedstoneMode
import de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import org.testng.Assert.assertFalse
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import org.testng.annotations.DataProvider
import java.nio.file.Path
import java.util.UUID
import de.bixilon.minosoft.data.container.machine.MachineAccessMode

@Test(groups = ["modding", "neoforge"])
class NeoForgeMachineIntegrationTest {
    @DataProvider(name = "electricMachines")
    fun electricMachines(): Array<Array<String>> = arrayOf(
        arrayOf("energized_smelter"), arrayOf("crusher"), arrayOf("enrichment_chamber"), arrayOf("precision_sawmill"),
    )

    @Test(dataProvider = "electricMachines")
    fun `machine envelope properties and rollback use native container state and scoped cleanup`(name: String) {
        val sawmill = name == "precision_sawmill"
        val progressIndex = if (sawmill) 12 else 11
        val trackerCount = if (sawmill) 14 else 13
        val path = System.getenv("MINOSOFT_REFERENCE_CATALOG") ?: throw SkipException("Set MINOSOFT_REFERENCE_CATALOG to an upstream export.")
        val catalog = RemoteRegistryCatalogReader.read(Path.of(path))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val machine = ResourceLocation.of("mekanism:$name")
        val open = ResourceLocation.of("neoforge:advanced_open_screen")
        val update = ResourceLocation.of("mekanism:update_container")
        val adapter = NeoForgeMachineAdapter(catalog)
        SessionContentBridge.register("test:machine-content", catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[machine]).states.default
            val registration = adapter.register("test:machine")
            var original: MachineContainer? = null
            try {
                val opening = OutByteBuffer().apply {
                    writeVarInt(5); writeVarInt(catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
                    writeByte(8); writeShort(7); writeBareByteArray("Smelter".encodeToByteArray())
                    writeVarInt(8); writeLong(4L)
                }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, open, opening))
                val container = session.player.items.opened as MachineContainer
                original = container
                assertFalse(container.cycleRedstone())
                assertEquals(container.id, 5)
                assertEquals(container.layout.machineSlots, if (sawmill) 6 else 5)
                if (sawmill) {
                    assertEquals(container.layout.visibleSlots.filter { !it.insertable }.map { it.id }, listOf(3, 4))
                }
                assertEquals(container.type.identifier, machine)
                val wrongContext = OutByteBuffer().apply {
                    writeVarInt(6); writeVarInt(catalog.registries.getValue("minecraft:menu").getValue("mekanism:metallurgic_infuser"))
                    writeByte(8); writeShort(7); writeBareByteArray("Blocked".encodeToByteArray())
                    writeVarInt(8); writeLong(4L)
                }.toArray()
                assertTrue(runCatching { ClientPayloadChannels.dispatch(session, open, wrongContext) }.exceptionOrNull() is IllegalArgumentException)
                assertEquals(session.player.items.opened, container)
                val mismatchedMenu = if (name == "crusher") "enrichment_chamber" else "crusher"
                val mismatched = OutByteBuffer().apply {
                    writeVarInt(6); writeVarInt(catalog.registries.getValue("minecraft:menu").getValue("mekanism:$mismatchedMenu"))
                    writeByte(8); writeShort(7); writeBareByteArray("Blocked".encodeToByteArray())
                    writeVarInt(8); writeLong(4L)
                }.toArray()
                assertTrue(runCatching { ClientPayloadChannels.dispatch(session, open, mismatched) }.exceptionOrNull() is IllegalArgumentException)
                assertEquals(session.player.items.opened, container)
                assertNull(container.getSlotType(0))
                val prelude = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(3)
                    writeVarInt(15); writeShort(4); writeVarLong(20000L); writeShort(0)
                    writeVarInt(15); writeShort(5); writeVarLong(50L); writeShort(0)
                    writeVarInt(4); writeShort(progressIndex + 1); writeVarInt(200)
                }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, prelude))
                assertEquals(container.machineState.snapshot.revision, 0L)
                assertNull(container.machineState.snapshot.energy)
                val full = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(trackerCount)
                    for (index in 0 until trackerCount) {
                        when (index) {
                            0 -> { writeVarInt(7); writeShort(0); writeVarInt(1); writeByte(0) }
                            1, 2, progressIndex, progressIndex + 1 -> { writeVarInt(4); writeShort(index); writeVarInt(if (index == progressIndex) 30 else if (index == progressIndex + 1) 200 else 0) }
                            in 3..6 -> { writeVarInt(15); writeShort(index); writeVarLong(when (index) { 4 -> 20000L; 5 -> 50L; 6 -> 10000L; else -> 0L }); writeShort(0) }
                            else -> { writeVarInt(0); writeShort(index); writeByte(0) }
                        }
                    }
                }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, full))
                val network = session.connection as TestNetwork
                network.active = true
                while (network.take() != null) { /* discard setup packets */ }
                assertEquals(container.machineState.snapshot.redstoneMode, MachineRedstoneMode.IGNORED)
                assertTrue(container.cycleRedstone())
                val next = network.take() as ChannelC2SP
                assertEquals(next.channel.toString(), "mekanism:gui_interact")
                assertTrue(next.rawData)
                assertEquals(next.data, byteArrayOf(2, 35, 0, 0, 0, 0, 0, 0, 0, 4, 0))
                assertTrue(container.cycleRedstone(reverse = true))
                assertEquals((network.take() as ChannelC2SP).data, byteArrayOf(2, 36, 0, 0, 0, 0, 0, 0, 0, 4, 0))
                // Requests do not predict state. Only source updates select supported modes.
                assertEquals(container.machineState.snapshot.redstoneMode, MachineRedstoneMode.IGNORED)
                session.world[BlockPosition(0, 4, 0)] = null
                assertFalse(container.cycleRedstone())
                session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[machine]).states.default
                network.active = false
                assertFalse(container.cycleRedstone())
                network.active = true
                assertNull(network.take())
                if (sawmill) {
                    val blocked = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(0); writeShort(10); writeByte(1) }.toArray()
                    assertTrue(ClientPayloadChannels.dispatch(session, update, blocked))
                    assertEquals(container.machineState.snapshot.properties["not_enough_secondary_output_space"], 1L)
                    assertEquals(container.machineState.snapshot.progress?.value, 30L.toBigInteger())
                }
                val initial = container.machineState.snapshot
                assertEquals(initial.energy?.value, 100_000_000L.toBigInteger())
                assertEquals(initial.progress?.value, 30L.toBigInteger())
                val invalid = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(4); writeShort(progressIndex); writeVarInt(201) }.toArray()
                assertTrue(runCatching { ClientPayloadChannels.dispatch(session, update, invalid) }.exceptionOrNull() is IllegalArgumentException)
                assertEquals(container.machineState.snapshot, initial)
                val fraction = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(6); writeShort(6); writeShort(1234) }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, fraction))
                assertEquals(container.machineState.snapshot.energy?.value, 100_001_234L.toBigInteger())
                assertEquals(container.machineState.snapshot.progress?.value, 30L.toBigInteger())
                val accessBody = OutByteBuffer().apply {
                    writeByte(1); writeString("Security"); writeByte(1); writeLong(1L); writeLong(2L)
                    writeString("Owner"); writeVarInt(2); writeByte(1); writeVarInt(1); writeString("Trusted")
                }.toArray()
                val access = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(1); writeVarInt(7); writeShort(0); writeVarInt(accessBody.size); writeBareByteArray(accessBody)
                }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, access))
                assertEquals(container.machineState.snapshot.access?.owner, UUID(1L, 2L))
                assertEquals(container.machineState.snapshot.access?.mode, MachineAccessMode.TRUSTED)
                assertEquals(container.machineState.snapshot.access?.trustedPlayers, listOf("Trusted"))
                assertEquals(container.machineState.snapshot.energy?.value, 100_001_234L.toBigInteger())
                val stale = OutByteBuffer().apply { writeByte(6); writeByte(127) }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, stale))
                assertEquals(container.machineState.snapshot.revision, if (sawmill) 4L else 3L)
                assertEquals(adapter.snapshot()["energyJoules"], "10000.1234")
                for ((wire, expected) in listOf(1 to MachineRedstoneMode.HIGH, 2 to MachineRedstoneMode.LOW, 3 to MachineRedstoneMode.PULSE, 0 to MachineRedstoneMode.IGNORED)) {
                    val mode = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(4); writeShort(2); writeVarInt(wire) }.toArray()
                    assertTrue(ClientPayloadChannels.dispatch(session, update, mode))
                    assertEquals(container.machineState.snapshot.redstoneMode, expected)
                }
                val accepted = container.machineState.snapshot
                val badMode = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(4); writeShort(2); writeVarInt(4) }.toArray()
                assertTrue(runCatching { ClientPayloadChannels.dispatch(session, update, badMode) }.exceptionOrNull() is IllegalArgumentException)
                assertEquals(container.machineState.snapshot, accepted)
                session.player.items.opened = null
                assertFalse(container.cycleRedstone())
                session.player.items.opened = container
            } finally {
                registration.close()
                registration.close()
            }
            assertNull(session.player.items.opened)
            assertNull(session.player.items.containers[5])
            assertTrue(adapter.snapshot().isEmpty())
            val retired = requireNotNull(original)
            session.player.items.opened = retired
            session.player.items.containers[5] = retired
            assertFalse(retired.cycleRedstone())
            session.player.items.opened = null
            session.player.items.containers.remove(5)
            assertTrue(!ClientPayloadChannels.dispatch(session, open, byteArrayOf()))
        }
    }
}
