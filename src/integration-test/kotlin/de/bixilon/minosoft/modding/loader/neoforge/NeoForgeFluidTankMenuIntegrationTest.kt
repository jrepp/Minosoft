/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.container.machine.ContainerTransferMode
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.ContentPlacementRules
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.DataProvider
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class NeoForgeFluidTankMenuIntegrationTest {
    private fun root() = Path.of(System.getenv("MINOSOFT_FLUID_TANK_MENU_FIXTURES") ?: throw SkipException("Set original tank fixtures"))
    private fun sources(): List<JsonNode> = ObjectMapper().readTree(Files.readAllBytes(root().resolve("manifest.json")))["fluidTanks"].toList()
    @DataProvider(name = "tanks") fun tanks(): Array<Array<String>> = sources().map { arrayOf(it["block"].asText()) }.toTypedArray()
    @Test(dataProvider = "tanks") fun `all five source tank menus retain passive state slots transfer semantics and retirement`(name: String) {
        val source = sources().single { it["block"].asText() == name }
        assertEquals(source["properties"].size(), 4); assertEquals(source["slots"].size(), 43)
        assertEquals(source["commands"]["NEXT_MODE"].asInt(), 33); assertEquals(source["commands"]["PREVIOUS_MODE"].asInt(), 34)
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned pack")))
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val position = BlockPosition(0, 4, 0)
        val blockId = ResourceLocation.of(name)
        val menuId = ResourceLocation.of("mekanism:fluid_tank")
        val open = ResourceLocation.of("neoforge:advanced_open_screen")
        val update = ResourceLocation.of("mekanism:update_container")
        val opening = OutByteBuffer().apply {
            writeVarInt(1); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(menuId.toString()))
            writeByte(8); writeShort(4); writeBareByteArray("Tank".encodeToByteArray()); writeVarInt(8); writeLong(4L)
        }.toArray()
        fun deliver(channel: ResourceLocation, payload: ByteArray) = ClientPayloadChannels.dispatch(session, channel, payload)
        fun packet(key: String): ByteArray {
            val receipt = source[key];val bytes = Files.readAllBytes(root().resolve(receipt["file"].asText()))
            assertEquals(bytes.size, receipt["bytes"].asInt());assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), receipt["sha256"].asText());return bytes
        }
        SessionContentBridge.register("test:tank-content", target.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            val block = requireNotNull(session.registries.block[blockId]);session.world[position] = block.states.default
            val predictionTarget = BlockTarget(Vec3d(.5, 5.0, .5), 2.0, Directions.UP, requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default, null, position)
            MekanismPlacement.register("test:tank-placement", target.catalog).use {
                val predicted = ContentPlacementRules.predict(session, block, predictionTarget, ItemStack(requireNotNull(session.registries.item[blockId])))
                assertFalse(predicted.properties.keys.any { key -> key.name == "facing" })
            }
            MekanismFluidTankConfigurations().use { config ->
                val adapter = NeoForgeMachineAdapter(target.catalog)
                var retired: MachineContainer? = null
                adapter.register("test:tank-menu", cubeTier = { _, _ -> error("No cube in tank fixture") }, fluidCapacity = config::capacity).use {
                    expectThrows(IllegalArgumentException::class.java) { deliver(open, opening) };assertNull(session.player.items.opened)
                    config.accept(session, NeoForgeConfigPayload(MekanismFluidTankConfigurations.FILE_NAME, Files.readAllBytes(root().resolve("tiers.toml"))))
                    assertTrue(deliver(open, opening));val container = session.player.items.opened as MachineContainer;retired = container
                    assertEquals(container.layout.machineSlots, 2);assertEquals(container.layout.equipmentSlots.map { slot -> slot.id }, (38..42).toList())
                    assertNull(container.upgradeControl);assertFalse(container.canControlRedstone);assertTrue(container.canControlContainerTransfer)
                    assertFalse(container.cycleContainerTransfer())
                    assertTrue(deliver(update, packet("initial")));assertNull(container.machineState.snapshot.energy)
                    assertEquals(container.machineState.snapshot.containerTransferMode, ContainerTransferMode.BOTH)
                    assertTrue(deliver(update, packet("seeded")))
                    val accepted = container.machineState.snapshot
                    val capacity = config.capacity(session, blockId.path.removeSuffix("_fluid_tank"))
                    assertEquals(accepted.tanks.single().capacity, capacity.toLong());assertEquals(accepted.tanks.single().fluid.toString(), "minecraft:water")
                    assertEquals(accepted.tanks.single().amount, 1000L)
                    val bad = OutByteBuffer().apply { writeByte(1);writeVarInt(1);writeVarInt(4);writeShort(3);writeVarInt(3) }.toArray()
                    expectThrows(IllegalArgumentException::class.java) { deliver(update, bad) };assertSame(container.machineState.snapshot, accepted)
                    val network = session.connection as TestNetwork;network.active = true
                    while (network.take() != null) { /* setup */ }
                    assertTrue(container.cycleContainerTransfer())
                    val command = network.take() as ChannelC2SP
                    assertEquals(command.channel.toString(), "mekanism:gui_interact");assertEquals(command.data, byteArrayOf(2, 33, 0, 0, 0, 0, 0, 0, 0, 4, 0))
                    assertSame(container.machineState.snapshot, accepted)
                    assertTrue(deliver(update, packet("nextMode")));assertEquals(container.machineState.snapshot.containerTransferMode, ContainerTransferMode.FILL_CONTAINERS)
                    assertTrue(container.cycleContainerTransfer(reverse = true));assertEquals((network.take() as ChannelC2SP).data, byteArrayOf(2, 34, 0, 0, 0, 0, 0, 0, 0, 4, 0))
                    session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                    assertFalse(container.cycleContainerTransfer());assertNull(network.take())
                }
                assertFalse(requireNotNull(retired).cycleContainerTransfer());assertNull(session.player.items.opened)
            }
        }
    }
}
