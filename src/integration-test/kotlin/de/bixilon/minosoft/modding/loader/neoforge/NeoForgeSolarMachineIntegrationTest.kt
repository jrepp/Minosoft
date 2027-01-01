/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.stack.ItemStack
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
import de.bixilon.minosoft.protocol.packets.s2c.play.container.ContainerItemsS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertSame
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class NeoForgeSolarMachineIntegrationTest {
    @Test
    fun `solar trackers normalize native energy rates with atomic rejection and missing config blocks opening`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the pinned two-module pack"))
        val catalog = RemoteRegistryCatalogReader.read(root.resolve("metadata/registry-snapshot.json"))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val machine = ResourceLocation.of("mekanismgenerators:solar_generator")
        val open = ResourceLocation.of("neoforge:advanced_open_screen")
        val update = ResourceLocation.of("mekanism:update_container")
        val opening = OutByteBuffer().apply {
            writeVarInt(5); writeVarInt(catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
            writeByte(8); writeShort(5); writeBareByteArray("Solar".encodeToByteArray())
            writeVarInt(8); writeLong(4L)
        }.toArray()
        fun energy(index: Int, whole: Long, fraction: Int = 0) = OutByteBuffer().apply {
            writeByte(5); writeVarInt(1); writeVarInt(15); writeShort(index); writeVarLong(whole); writeShort(fraction)
        }.toArray()
        SessionContentBridge.register("test:solar-content", catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[machine]).states.default
            NeoForgeMachineAdapter(catalog).register("test:solar-missing-config").use {
                expectThrows(IllegalStateException::class.java) { ClientPayloadChannels.dispatch(session, open, opening) }
                assertNull(session.player.items.opened)
                assertNull(session.player.items.containers[5])
            }
            val iron = requireNotNull(session.registries.item[ResourceLocation.of("minecraft:iron_ingot")])
            session.player.items.inventory.setHotbarSlot(0, ItemStack(iron))
            val adapter = NeoForgeMachineAdapter(catalog) { 960_000_000L }
            adapter.register("test:solar").use {
                assertTrue(ClientPayloadChannels.dispatch(session, open, opening))
                val container = session.player.items.opened as MachineContainer
                assertEquals(container.layout.machineSlots, 3)
                assertEquals(container.layout.visibleSlots.single().id, 2)
                assertNull(container.getSlotType(0))
                assertNull(container.getSlotType(1))
                // Independent upstream slot order: 2 upgrades + 1 energy + 27 inventory + 9 hotbar.
                assertEquals(container.items[30]?.count, 1)
                val contents = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(1); writeVarInt(39)
                    repeat(39) { slot ->
                        writeBoolean(slot == 30)
                        if (slot == 30) { writeVarInt(session.registries.item.getId(iron)); writeByte(3); writeByte(0) }
                    }
                    writeBoolean(false)
                }.toArray()
                val itemBuffer = PlayInByteBuffer(contents, session)
                ContainerItemsS2CP(itemBuffer).handle(session)
                assertEquals(itemBuffer.offset, itemBuffer.size)
                assertEquals(session.player.items.inventory.getHotbarSlot(0)?.item, iron)
                assertEquals(session.player.items.inventory.getHotbarSlot(0)?.count, 3)
                assertNull(session.player.items.inventory.getHotbarSlot(2))
                assertTrue(ClientPayloadChannels.dispatch(session, update, energy(4, 1000, 1250)))
                assertEquals(container.machineState.snapshot.revision, 0L)
                val full = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(8)
                    for (index in 0..7) when (index) {
                        0 -> { writeVarInt(7); writeShort(0); writeVarInt(1); writeByte(0) }
                        1, 2 -> { writeVarInt(4); writeShort(index); writeVarInt(0) }
                        5 -> { writeVarInt(0); writeShort(5); writeByte(1) }
                        else -> {
                            writeVarInt(15); writeShort(index)
                            writeVarLong(when (index) { 4 -> 1000; 6 -> 88; 7 -> 44; else -> 0 })
                            writeShort(when (index) { 4 -> 1250; 6 -> 7900; 7 -> 3950; else -> 0 })
                        }
                    }
                }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, full))
                val initial = container.machineState.snapshot
                val quantum = requireNotNull(initial.energyQuantityUnit)
                assertEquals(quantum, de.bixilon.minosoft.modding.api.energy.EnergyUnits.jouleQuanta(4))
                // Controlled local replay consumes the normalized quantity; the remote replica is untouched.
                val local = de.bixilon.minosoft.modding.api.energy.AtomicEnergyStorage(quantum,
                    requireNotNull(initial.energy).capacity, requireNotNull(initial.energy).value)
                val compatibility = de.bixilon.minosoft.modding.loader.fabric.FabricEnergyStorage(quantum, 100_000L)
                val transferred = local.transferTo(compatibility.atomicStorage, 10_000L.toBigInteger())
                assertEquals(transferred.committedAmount, 10_000L.toBigInteger())
                assertEquals(compatibility.amount, 10_000L)
                assertSame(container.machineState.snapshot, initial)
                assertEquals(initial.energy?.capacity, 960_000_000L.toBigInteger())
                assertEquals(initial.energy?.value, 10_001_250L.toBigInteger())
                assertEquals(initial.energyProductionPerTick, 443_950L.toBigInteger())
                assertEquals(initial.maxEnergyOutputPerTick, 887_900L.toBigInteger())
                assertEquals(initial.properties["sees_sun"], 1L)
                assertNull(initial.progress)
                val duplicate = OutByteBuffer().apply {
                    writeByte(5); writeVarInt(2)
                    repeat(2) { writeVarInt(15); writeShort(4); writeVarLong(2000L); writeShort(0) }
                }.toArray()
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, update, duplicate) }
                assertEquals(container.machineState.snapshot, initial)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, update, energy(4, 96_001)) }
                assertEquals(container.machineState.snapshot, initial)
                val fraction = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(6); writeShort(4); writeShort(5000) }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, fraction))
                assertEquals(container.machineState.snapshot.energy?.value, 10_005_000L.toBigInteger())
                assertEquals(container.machineState.snapshot.energyProductionPerTick, initial.energyProductionPerTick)
                val stale = OutByteBuffer().apply { writeByte(6); writeByte(127) }.toArray()
                assertTrue(ClientPayloadChannels.dispatch(session, update, stale))
                assertEquals(container.machineState.snapshot.revision, 2L)
            }
            assertNull(session.player.items.opened)
            assertNull(session.player.items.containers[5])
            assertTrue(adapter.snapshot().isEmpty())
        }
    }
}
