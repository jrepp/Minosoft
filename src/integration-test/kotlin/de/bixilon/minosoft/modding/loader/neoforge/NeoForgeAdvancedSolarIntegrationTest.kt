/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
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
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class NeoForgeAdvancedSolarIntegrationTest {
    @Test
    fun `advanced solar uses its source capacity and the shared solar tracker schema with owned cleanup`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the pinned two-module pack"))
        val catalog = RemoteRegistryCatalogReader.read(root.resolve("metadata/registry-snapshot.json"))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val machine = ResourceLocation.of("mekanismgenerators:advanced_solar_generator")
        val open = ResourceLocation.of("neoforge:advanced_open_screen")
        val update = ResourceLocation.of("mekanism:update_container")
        val opening = OutByteBuffer().apply {
            writeVarInt(5); writeVarInt(catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
            writeByte(8); writeShort(8); writeBareByteArray("Advanced".encodeToByteArray())
            writeVarInt(8); writeLong(4L)
        }.toArray()
        var capacity: java.math.BigInteger? = null
        SessionContentBridge.register("test:advanced-solar-content", catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            val position = BlockPosition(0, 4, 0)
            session.world[position] = requireNotNull(session.registries.block[machine]).states.default
            val adapter = NeoForgeMachineAdapter(catalog, NeoForgeMachineAdapter.GeneratorLimits(
                advancedSolar = { requireNotNull(capacity) }))
            adapter.register("test:advanced-solar").use {
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, open, opening) }
                assertNull(session.player.items.opened)
                assertNull(session.player.items.containers[5])
                capacity = java.math.BigInteger("184467440737095516159999")
                // Menu context must match the actual source block, not any Solar subclass.
                session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("mekanismgenerators:solar_generator")]).states.default
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, open, opening) }
                assertNull(session.player.items.opened)
                session.world[position] = requireNotNull(session.registries.block[machine]).states.default
                assertTrue(ClientPayloadChannels.dispatch(session, open, opening))
                val container = session.player.items.opened as MachineContainer
                assertEquals(container.layout.machineSlots, 3)
                assertEquals(container.layout.visibleSlots.single().id, 2)
                assertNull(container.getSlotType(0)); assertNull(container.getSlotType(1))
                val full = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(8)
                    for (index in 0..7) when (index) {
                        0 -> { writeVarInt(7); writeShort(0); writeVarInt(1); writeByte(0) }
                        1, 2 -> { writeVarInt(4); writeShort(index); writeVarInt(0) }
                        5 -> { writeVarInt(0); writeShort(5); writeByte(1) }
                        else -> {
                            writeVarInt(15); writeShort(index)
                            writeVarLong(when (index) { 3, 4 -> -1L; 6 -> 600; 7 -> 300; else -> 0 })
                            writeShort(if (index == 3 || index == 4) 9999 else 1250)
                        }
                    }
                }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, full))
                val initial = container.machineState.snapshot
                assertEquals(initial.energy?.capacity, java.math.BigInteger("184467440737095516159999"))
                assertEquals(initial.energy?.value, initial.energy?.capacity)
                assertEquals(initial.energyInputPerTick, initial.energy?.capacity)
                assertEquals(initial.energyProductionPerTick, 3_001_250L.toBigInteger())
                assertEquals(initial.maxEnergyOutputPerTick, 6_001_250L.toBigInteger())
                assertEquals(initial.properties["sees_sun"], 1L)
                val malformed = full + byteArrayOf(0)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, update, malformed) }
                assertSame(container.machineState.snapshot, initial)
                val blocked = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(2)
                    writeVarInt(0); writeShort(5); writeByte(0)
                    writeVarInt(15); writeShort(7); writeVarLong(0); writeShort(0)
                }.toArray()
                ClientPayloadChannels.dispatch(session, update, blocked)
                assertEquals(container.machineState.snapshot.properties["sees_sun"], 0L)
                assertEquals(container.machineState.snapshot.energyProductionPerTick, java.math.BigInteger.ZERO)
            }
            assertNull(session.player.items.opened)
            assertNull(session.player.items.containers[5])
            assertTrue(adapter.snapshot().isEmpty())
        }
    }
}
