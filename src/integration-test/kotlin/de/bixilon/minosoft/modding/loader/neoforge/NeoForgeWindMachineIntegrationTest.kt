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
import java.math.BigInteger
import java.nio.file.Path

class NeoForgeWindMachineIntegrationTest {
    private fun storage(value: String = "200000") = NeoForgeConfigPayload(MekanismWindConfigurations.STORAGE,
        "[storage]\nwindGenerator=\"$value\"\n".encodeToByteArray())
    private fun settings(base: String = "60", max: String = "480") = NeoForgeConfigPayload(MekanismWindConfigurations.GENERATORS,
        "[generators.wind_generator]\nwindGenerationMin=\"$base\"\ngenerationMax=\"$max\"\n".encodeToByteArray())

    @Test
    fun `wind normalizes a dimensionless multiplier into potential energy without claiming actual production`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the pinned two-module pack"))
        val catalog = RemoteRegistryCatalogReader.read(root.resolve("metadata/registry-snapshot.json"))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val machine = ResourceLocation.of("mekanismgenerators:wind_generator")
        val open = ResourceLocation.of("neoforge:advanced_open_screen")
        val update = ResourceLocation.of("mekanism:update_container")
        val opening = OutByteBuffer().apply {
            writeVarInt(5); writeVarInt(catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
            writeByte(8); writeShort(4); writeBareByteArray("Wind".encodeToByteArray())
            writeVarInt(8); writeLong(4L)
        }.toArray()
        fun property(type: Int, index: Int, write: OutByteBuffer.() -> Unit) = OutByteBuffer().apply {
            writeByte(5); writeVarInt(1); writeVarInt(type); writeShort(index); write()
        }.toArray()
        MekanismWindConfigurations().use { config ->
            SessionContentBridge.register("test:wind-content", catalog.externalContent()) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
                session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[machine]).states.default
                val adapter = NeoForgeMachineAdapter(catalog, NeoForgeMachineAdapter.GeneratorLimits(wind = config::limits))
                adapter.register("test:wind").use {
                    config.accept(session, storage())
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, open, opening) }
                    assertNull(session.player.items.opened)
                    config.accept(session, settings())
                    assertTrue(ClientPayloadChannels.dispatch(session, open, opening))
                    val container = session.player.items.opened as MachineContainer
                    assertEquals(container.layout.machineSlots, 3)
                    assertEquals(container.layout.visibleSlots.single().id, 2)
                    assertNull(container.getSlotType(0)); assertNull(container.getSlotType(1))
                    val full = OutByteBuffer().apply {
                        writeByte(5); writeVarInt(7)
                        for (index in 0..6) when (index) {
                            0 -> { writeVarInt(7); writeShort(0); writeVarInt(1); writeByte(0) }
                            1, 2 -> { writeVarInt(4); writeShort(index); writeVarInt(0) }
                            6 -> { writeVarInt(0); writeShort(6); writeByte(0) }
                            else -> {
                                writeVarInt(15); writeShort(index)
                                writeVarLong(when (index) { 4 -> 12; 5 -> 2; else -> 0 })
                                writeShort(if (index == 5) 5000 else 1250)
                            }
                        }
                    }.toArray()
                    ClientPayloadChannels.dispatch(session, update, full)
                    val initial = container.machineState.snapshot
                    assertEquals(initial.energy?.capacity, 2_000_000_000L.toBigInteger())
                    assertEquals(initial.energy?.value, 121250L.toBigInteger())
                    assertEquals(initial.energyInputPerTick, 1250L.toBigInteger())
                    assertEquals(initial.energyPotentialPerTick, 1_500_000L.toBigInteger())
                    assertEquals(initial.maxEnergyOutputPerTick, 9_600_000L.toBigInteger())
                    assertNull(initial.energyProductionPerTick)
                    for (bad in listOf(full + byteArrayOf(0), property(15,5) { writeVarLong(1); writeShort(10000) },
                        property(0,6) { writeByte(2) }, property(4,5) { writeVarInt(2) },
                        property(15,4) { writeVarLong(200001); writeShort(0) })) {
                        expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, update, bad) }
                        assertSame(container.machineState.snapshot, initial)
                    }
                    // Incremental fractional FixedDecimal update preserves the multiplier's whole part.
                    ClientPayloadChannels.dispatch(session, update, property(6,5) { writeShort(1250) })
                    assertEquals(container.machineState.snapshot.energyPotentialPerTick, 1_275_000L.toBigInteger())
                    ClientPayloadChannels.dispatch(session, update, property(0,6) { writeByte(1) })
                    assertEquals(container.machineState.snapshot.energyPotentialPerTick, BigInteger.ZERO)
                    assertEquals(container.machineState.snapshot.properties["dimension_blacklisted"], 1L)
                }
                assertNull(session.player.items.opened)
                assertNull(session.player.items.containers[5])
                assertTrue(adapter.snapshot().isEmpty())
            }
        }
    }

    @Test
    fun `wind limits require both configs and reject malformed replacement while preserving exact saturation`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val maximum = BigInteger("184467440737095516159999")
        val config = MekanismWindConfigurations()
        expectThrows(IllegalArgumentException::class.java) { config.limits(session) }
        config.accept(session, settings("0.0001", "18446744073709551615.9999"))
        expectThrows(IllegalArgumentException::class.java) { config.limits(session) }
        for (value in listOf("0", "-1", "NaN", "1e4", "1.00001", "18446744073709551616")) {
            expectThrows(IllegalArgumentException::class.java) { config.accept(session, storage(value)) }
        }
        config.accept(session, storage("18446744073709551615.9999"))
        val limits = config.limits(session)
        assertEquals(limits.capacity, maximum)
        assertEquals(limits.maxOutput, maximum)
        assertEquals(limits.potential(9999L.toBigInteger()), BigInteger.ZERO)
        assertEquals(limits.potential(10000L.toBigInteger()), BigInteger.ONE)
        assertEquals(MekanismWindConfigurations.Limits(maximum, maximum, maximum).potential(maximum), maximum)
        expectThrows(IllegalArgumentException::class.java) { config.accept(session, storage()) }
        expectThrows(IllegalArgumentException::class.java) { config.accept(session, settings()) }
        assertEquals(config.limits(session), limits)
        config.close()
        expectThrows(IllegalArgumentException::class.java) { config.limits(session) }
        for (bytes in listOf(ByteArray(65_537), "[storage]\nwindGenerator=1".encodeToByteArray(),
            "[storage]\nwindGenerator=\"1\"\nwindGenerator=\"2\"".encodeToByteArray())) {
            expectThrows(Exception::class.java) { config.accept(session, NeoForgeConfigPayload(MekanismWindConfigurations.STORAGE, bytes)) }
        }
        expectThrows(IllegalArgumentException::class.java) { config.limits(session) }
    }
}
