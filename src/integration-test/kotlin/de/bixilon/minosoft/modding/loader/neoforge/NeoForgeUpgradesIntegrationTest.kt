/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.slots.RemoveOnlySlotType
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

class NeoForgeUpgradesIntegrationTest {
    private fun root(): Path = Path.of(System.getenv("MINOSOFT_UPGRADE_FIXTURES") ?: throw SkipException("Set original upgrade fixtures"))
    private fun records(): List<JsonNode> = ObjectMapper().readTree(Files.readString(root().resolve("manifest.json"))).let { it["factories"].toList() + it["machines"].toList() }
    @DataProvider(name = "machines") fun machines(): Array<Array<String>> = records().map { arrayOf(it["block"].asText()) }.toTypedArray()

    @Test(dataProvider = "machines")
    fun `original upgrade extension and combined packets remain atomic across all supported machines`(name: String) {
        val source = records().single { it["block"].asText() == name }
        val upgrades = source["upgrades"]
        assertTrue(upgrades["supported"].asBoolean())
        val expected = upgrades["types"].toList()
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned pack")))
        val id = ResourceLocation.of(name)
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val limits = NeoForgeMachineAdapter.GeneratorLimits(solar = { 96000L }, advancedSolar = { 200_000L.toBigInteger() },
            bio = { MekanismBioGeneratorConfigurations.Limits(1_600_000_000L.toBigInteger(), 24000, 3_500_000L.toBigInteger()) },
            gas = { MekanismGasGeneratorConfigurations.Limits(2_000_000_000L.toBigInteger(), 18000) },
            wind = { MekanismWindConfigurations.Limits(200_000_000L.toBigInteger(), 4800L.toBigInteger(), 96000L.toBigInteger()) },
            heat = { MekanismHeatConfigurations.Limits(1_600_000_000L.toBigInteger(), 24000L, 160000L.toBigInteger()) })
        var retired: MachineContainer? = null
        SessionContentBridge.register("test:upgrade-content", target.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0, 4, 0)] = requireNotNull(session.registries.block[id]).states.default
            val adapter = NeoForgeMachineAdapter(target.catalog, limits)
            adapter.register("test:upgrade-menu").use {
                val menu = if (name.endsWith("_factory")) "mekanism:factory" else name
                val opening = OutByteBuffer().apply {
                    writeVarInt(1); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(menu))
                    writeByte(8); writeShort(7); writeBareByteArray("Upgrade".encodeToByteArray()); writeVarInt(8); writeLong(4L)
                }.toArray()
                ClientPayloadChannels.dispatch(session, ResourceLocation.of("neoforge:advanced_open_screen"), opening)
                val container = session.player.items.opened as MachineContainer
                retired = container
                val control = requireNotNull(container.upgradeControl)
                assertFalse(control.open(container), "Wait for base source state")
                val channel = ResourceLocation.of("mekanism:update_container")
                fun packet(receipt: JsonNode): ByteArray = Files.readAllBytes(root().resolve(receipt["file"].asText())).also { bytes ->
                    assertEquals(bytes.size, receipt["bytes"].asInt())
                    assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), receipt["sha256"].asText())
                }
                ClientPayloadChannels.dispatch(session, channel, packet(source["initial"]))
                assertNull(container.machineState.snapshot.upgrades)
                assertNull(container.getSlotType(0)); assertNull(container.getSlotType(1))
                val network = session.connection as TestNetwork
                network.active = true
                while (network.take() != null) { /* setup */ }
                assertTrue(control.open(container)); assertTrue(control.pending(container)); assertFalse(control.open(container))
                val selected = network.take() as ChannelC2SP
                assertEquals(selected.channel.toString(), "mekanism:window_select")
                assertEquals(selected.data, byteArrayOf(0, 8))
                val tracking = network.take() as ChannelC2SP
                assertEquals(tracking.channel.toString(), "mekanism:gui_interact")
                assertEquals(tracking.data, byteArrayOf(2, 3, 0, 0, 0, 0, 0, 0, 0, 4, 2))
                val accepted = container.machineState.snapshot
                val badSecurity = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(4); writeShort(1); writeVarInt(99) }.toArray()
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, channel, badSecurity) }
                assertEquals(container.machineState.snapshot, accepted)
                ClientPayloadChannels.dispatch(session, channel, packet(upgrades["initial"]))
                assertFalse(control.pending(container))
                val initial = requireNotNull(container.machineState.snapshot.upgrades)
                assertEquals(initial.entries.size, expected.size)
                expected.forEachIndexed { index, definition ->
                    assertEquals(initial.entries[index].id.toString(), "mekanism:" + definition["name"].asText())
                    assertEquals(initial.entries[index].maximum, definition["maximum"].asInt())
                    assertEquals(initial.entries[index].installed, 0)
                }
                assertNotNull(container.getSlotType(0)); assertEquals(container.getSlotType(1), RemoveOnlySlotType)
                assertFalse(control.remove(container, initial.entries.first().id, false))
                ClientPayloadChannels.dispatch(session, channel, packet(upgrades["seeded"]))
                val seeded = requireNotNull(container.machineState.snapshot.upgrades)
                assertEquals(seeded.progress.value, 5L.toBigInteger())
                expected.forEachIndexed { index, definition ->
                    assertEquals(seeded.entries[index].installed, minOf(definition["maximum"].asInt(), definition["ordinal"].asInt() + 1))
                }
                val beforeRemoval = container.machineState.snapshot
                assertTrue(control.remove(container, seeded.entries.first().id, false))
                assertEquals((network.take() as ChannelC2SP).data, byteArrayOf(2, 28, 0, 0, 0, 0, 0, 0, 0, 4, expected.first()["ordinal"].asInt().toByte()))
                assertTrue(control.remove(container, seeded.entries.first().id, true)); assertEquals((network.take() as ChannelC2SP).data[1].toInt(), 29)
                assertEquals(container.machineState.snapshot, beforeRemoval)
                for ((index, definition) in expected.withIndex()) {
                    val bad = OutByteBuffer().apply { writeByte(1); writeVarInt(1); writeVarInt(4); writeShort(upgrades["startIndex"].asInt() + 1 + index); writeVarInt(definition["maximum"].asInt() + 1) }.toArray()
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, channel, bad) }
                    assertEquals(container.machineState.snapshot, beforeRemoval)
                }
                ClientPayloadChannels.dispatch(session, channel, packet(upgrades["combined"]))
                assertEquals(container.machineState.snapshot.upgrades?.entries, seeded.entries)
                session.world[BlockPosition(0, 4, 0)] = null
                assertFalse(control.remove(container, seeded.entries.first().id, true)); assertNull(network.take())
            }
            assertNull(session.player.items.opened)
            assertFalse(requireNotNull(retired).upgradeControl!!.open(requireNotNull(retired)))
        }
    }
}
