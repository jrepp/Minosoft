/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class NeoForgeGasGeneratorIntegrationTest {
    @Test fun `original trackers normalize and invalid rates preserve accepted state`() {
        val root = Path.of(System.getenv("MINOSOFT_GAS_GENERATOR_FIXTURES") ?: throw SkipException("Set original gas generator fixtures"))
        val source = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["machines"].single { it["block"].asText().endsWith(":gas_burning_generator") }
        assertEquals(source["properties"].size(), 10)
        val receipt = source["initial"]
        val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()))
        assertEquals(bytes.size, receipt["bytes"].asInt())
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), receipt["sha256"].asText())
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned pack")))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val machine = de.bixilon.minosoft.data.registries.identified.ResourceLocation.of("mekanismgenerators:gas_burning_generator")
        val open = de.bixilon.minosoft.data.registries.identified.ResourceLocation.of("neoforge:advanced_open_screen")
        val updateChannel = de.bixilon.minosoft.data.registries.identified.ResourceLocation.of("mekanism:update_container")
        val opening = OutByteBuffer().apply {
            writeVarInt(1); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
            writeByte(8); writeShort(3); writeBareByteArray("Gas".encodeToByteArray()); writeVarInt(8); writeLong(4L)
        }.toArray()
        de.bixilon.minosoft.modding.runtime.content.SessionContentBridge.register("test:gas-content", target.content) { it === session }.use {
            de.bixilon.minosoft.modding.event.master.GlobalEventMaster.fire(de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent(session))
            session.events.fire(de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent(session, session.registries, de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent.States.POST))
            session.world[de.bixilon.minosoft.data.world.positions.BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[machine]).states.default
            MekanismGasGeneratorConfigurations().use { config ->
                val adapter = NeoForgeMachineAdapter(target.catalog, NeoForgeMachineAdapter.GeneratorLimits(gas = config::limits))
                adapter.register("test:gas-menu").use {
                    fun deliver(channel: de.bixilon.minosoft.data.registries.identified.ResourceLocation, payload: ByteArray) =
                        de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels.dispatch(session, channel, payload)
                    config.accept(session, NeoForgeConfigPayload(MekanismGasGeneratorConfigurations.GENERAL, Files.readAllBytes(root.resolve("general.toml"))))
                    expectThrows(IllegalArgumentException::class.java) { deliver(open, opening) }
                    assertNull(session.player.items.opened)
                    config.accept(session, NeoForgeConfigPayload(MekanismGasGeneratorConfigurations.GENERATORS, Files.readAllBytes(root.resolve("generators.toml"))))
                    assertTrue(deliver(open, opening))
                    val container = session.player.items.opened as de.bixilon.minosoft.data.container.machine.MachineContainer
                    assertEquals(container.layout.machineSlots, 4)
                    assertTrue(deliver(updateChannel, bytes))
                    val first = container.machineState.snapshot
                    val limits = config.limits(session)
                    assertEquals(first.energy?.capacity, limits.energyCapacity)
                    assertEquals(first.chemicals.single().capacity, limits.fuelCapacity)
                    assertEquals(first.energyProductionPerTick, 0L.toBigInteger())
                    fun update(usage: Double, ticks: Int) = OutByteBuffer().apply {
                        writeByte(1); writeVarInt(2); writeVarInt(2); writeShort(8); writeDouble(usage)
                        writeVarInt(4); writeShort(9); writeVarInt(ticks)
                    }.toArray()
                    for (usage in listOf(Double.NaN, Double.POSITIVE_INFINITY, -1.0, 256.01)) {
                        expectThrows(IllegalArgumentException::class.java) { deliver(updateChannel, update(usage, 40)) }
                    }
                    expectThrows(IllegalArgumentException::class.java) { deliver(updateChannel, update(0.5, -1)) }
                    assertSame(container.machineState.snapshot, first)
                    assertTrue(deliver(updateChannel, update(0.5, 40)))
                    val valid = container.machineState.snapshot
                    assertEquals(valid.revision, first.revision + 1)
                    val production = OutByteBuffer().apply {
                        writeByte(1); writeVarInt(1); writeVarInt(15); writeShort(6); writeVarLong(2); writeShort(1)
                    }.toArray()
                    assertTrue(deliver(updateChannel, production))
                    assertEquals(container.machineState.snapshot.energyProductionPerTick, 400_000L.toBigInteger(), "Round after the first source fixed-point multiply")
                    val fuel = OutByteBuffer().apply {
                        writeByte(1); writeVarInt(1); writeVarInt(10); writeShort(3); writeByte(1)
                        writeVarInt(target.catalog.registries.getValue("mekanism:gas").getValue("mekanism:ethene")); writeVarLong(9000)
                    }.toArray()
                    assertTrue(deliver(updateChannel, fuel))
                    val accepted = container.machineState.snapshot
                    assertEquals(accepted.chemicals.single().amount, 9000L)
                    assertEquals(accepted.chemicals.single().chemical.toString(), "mekanism:ethene")
                    val overflow = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(5); writeShort(3); writeVarLong(18001) }.toArray()
                    expectThrows(IllegalArgumentException::class.java) { deliver(updateChannel, overflow) }
                    assertSame(container.machineState.snapshot, accepted)
                }
            }
        }
    }
}
