/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.modding.event.master.EventMaster
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.chunk.update.block.SingleBlockUpdate
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class NeoForgeBioGeneratorIntegrationTest {
    @Test fun `original bio menu combines atomic trackers and independently replicated activity with owned retirement`() {
        val root = Path.of(System.getenv("MINOSOFT_BIO_GENERATOR_FIXTURES") ?: throw SkipException("Set original bio fixtures"))
        val source = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["machines"].single { it["block"].asText().endsWith(":bio_generator") }
        assertEquals(source["properties"].size(), 6)
        val receipt = source["initial"]
        val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()))
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), receipt["sha256"].asText())
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned pack")))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        // Match Session production parenting; the fixture helper isolates events by default.
        session::events.forceSet(EventMaster(GlobalEventMaster))
        val position = BlockPosition(0, 4, 0)
        val machine = ResourceLocation.of("mekanismgenerators:bio_generator")
        val opening = OutByteBuffer().apply {
            writeVarInt(1); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
            writeByte(8); writeShort(3); writeBareByteArray("Bio".encodeToByteArray()); writeVarInt(8); writeLong(4L)
        }.toArray()
        val open = ResourceLocation.of("neoforge:advanced_open_screen")
        val update = ResourceLocation.of("mekanism:update_container")
        fun deliver(channel: ResourceLocation, payload: ByteArray) = ClientPayloadChannels.dispatch(session, channel, payload)
        SessionContentBridge.register("test:bio-content", target.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            val block = requireNotNull(session.registries.block[machine])
            val inactive = block.states.first { s -> s.properties.entries.single { it.key.name == "active" }.value.toString() == "false" }
            val active = block.states.first { s -> s.properties.entries.single { it.key.name == "active" }.value.toString() == "true" }
            session.world[position] = inactive
            val previousListeners = GlobalEventMaster.size
            MekanismBioGeneratorConfigurations().use { config ->
                val adapter = NeoForgeMachineAdapter(target.catalog, NeoForgeMachineAdapter.GeneratorLimits(bio = config::limits))
                adapter.register("test:bio-menu").use {
                    config.accept(session, NeoForgeConfigPayload(MekanismBioGeneratorConfigurations.STORAGE, Files.readAllBytes(root.resolve("generator-storage.toml"))))
                    expectThrows(IllegalArgumentException::class.java) { deliver(open, opening) }
                    assertNull(session.player.items.opened)
                    for ((tank, rate) in listOf("0" to "350", "2147483648" to "350", "1.5" to "350", "24000" to "-1", "24000" to "NaN", "24000" to "0.00001")) {
                        val invalid = "[generators.bio_generator]\ntankCapacity=$tank\nbioGeneration=\"$rate\"\n".toByteArray()
                        expectThrows(IllegalArgumentException::class.java) { config.accept(session, NeoForgeConfigPayload(MekanismBioGeneratorConfigurations.GENERATORS, invalid)) }
                    }
                    config.accept(session, NeoForgeConfigPayload(MekanismBioGeneratorConfigurations.GENERATORS, Files.readAllBytes(root.resolve("generators.toml"))))
                    assertTrue(deliver(open, opening))
                    val container = session.player.items.opened as MachineContainer
                    assertEquals(container.layout.machineSlots, 4)
                    assertTrue(deliver(update, bytes))
                    val initial = container.machineState.snapshot
                    val limits = config.limits(session)
                    assertEquals(initial.energy?.capacity, limits.energyCapacity)
                    assertEquals(initial.tanks.single().capacity, limits.fuelCapacity)
                    assertEquals(initial.energyProductionPerTick, 0L.toBigInteger())
                    val chunk = requireNotNull(session.world.chunks[position.chunkPosition])
                    session.world[position] = active
                    SingleBlockUpdate(chunk, position, inactive, active).fire(session)
                    val running = container.machineState.snapshot
                    assertEquals(running.energyProductionPerTick, limits.generation)
                    assertTrue(running.revision > initial.revision)
                    SingleBlockUpdate(chunk, position, inactive, active).fire(session)
                    assertSame(container.machineState.snapshot, running)
                    // No inventory property packet accompanies this activity transition.
                    session.world[position] = inactive
                    SingleBlockUpdate(chunk, position, active, inactive).fire(session)
                    val stopped = container.machineState.snapshot
                    assertEquals(stopped.energyProductionPerTick, 0L.toBigInteger())
                    assertEquals(stopped.revision, running.revision + 1)
                    assertEquals(adapter.snapshot()["revision"], stopped.revision)
                    assertEquals(adapter.snapshot()["productionJoulesPerTick"], "0.0000")
                    val badFuel = OutByteBuffer().apply {
                        writeByte(1); writeVarInt(1); writeVarInt(9); writeShort(3); writeByte(1)
                        writeVarInt(target.catalog.registries.getValue("minecraft:fluid").getValue("mekanismgenerators:bioethanol"))
                        writeVarInt(Math.toIntExact(limits.fuelCapacity + 1)); writeByte(0)
                    }.toArray()
                    expectThrows(IllegalArgumentException::class.java) { deliver(update, badFuel) }
                    assertSame(container.machineState.snapshot, stopped)
                }
                assertEquals(GlobalEventMaster.size, previousListeners)
                assertNull(session.player.items.opened)
            }
        }
    }
}
