/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachinePortAction
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.data.container.machine.MachinePortRole
import de.bixilon.minosoft.data.container.machine.MachinePortKind
import de.bixilon.minosoft.data.container.machine.MachinePortSide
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
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class NeoForgeItemPortsIntegrationTest {
    @Test fun `all original item routes preserve permissions purpose domain commands and atomic replacement`() {
        val root = Path.of(System.getenv("MINOSOFT_ITEM_PORT_FIXTURES") ?: throw SkipException("Set original item-port fixtures"))
        val manifest = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))
        val records = manifest["factories"].toList() + manifest["machines"].filter { it.has("itemPorts") }
        assertEquals(records.size,45)
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact source pack")))
        IT.VERSION
        val session = createSession(worldSize = 1,version = "1.20.4")
        val network = session.connection as TestNetwork;network.active = true
        val position = BlockPosition(0,0,0);val domain = ResourceLocation.of("minecraft:item")
        val roles = mapOf("NONE" to MachinePortRole.GENERAL,"INPUT" to MachinePortRole.INPUT,"OUTPUT" to MachinePortRole.OUTPUT,"OUTPUT_1" to MachinePortRole.PRIMARY_OUTPUT,"OUTPUT_2" to MachinePortRole.SECONDARY_OUTPUT,"INPUT_OUTPUT" to MachinePortRole.COMBINED,"ENERGY" to MachinePortRole.POWER_ITEM,"EXTRA" to MachinePortRole.AUXILIARY)
        fun packet(receipt: JsonNode): ByteArray {
            val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()));assertEquals(bytes.size,receipt["bytes"].asInt())
            assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes
        }
        MekanismProcessorBlockEntity.register("test:item-port-hosts").use {
            SessionContentBridge.register("test:item-port-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                MekanismTileUpdates.register("test:item-port-wire").use {
                    for (record in records) {
                        val id = ResourceLocation.of(record["block"].asText());val block = requireNotNull(session.registries.block[id]);session.world[position] = block.states.default
                        val entity = requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismProcessorBlockEntity
                        val menu = if(id.path.endsWith("_factory")) "mekanism:factory" else id.toString()
                        val opening = OutByteBuffer().apply { writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(menu));writeByte(8);writeShort(4);writeBareByteArray("Item".encodeToByteArray());writeVarInt(8);writeLong(0L) }.toArray()
                        val adapter = NeoForgeMachineAdapter(target.catalog)
                        lateinit var container: MachineContainer
                        adapter.register("test:item-port-menu",cubeTier = { _,_ -> error("No cube") }).use {
                            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container = session.player.items.opened as MachineContainer
                            val control = requireNotNull(container.portControl)
                            assertTrue(control.configurations(container).isEmpty())
                            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
                            fun deliver(receipt: JsonNode) { assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(receipt))) }
                            deliver(record["itemPorts"]["initial"])
                            assertTrue(control.configurations(container).any { it.domain == domain })
                            assertNotNull(control.snapshot(container))
                            val energy = requireNotNull(control.snapshot(container))
                            for (sample in record["itemPorts"]["states"]) {
                                deliver(sample["packet"])
                                val config = control.configurations(container).single { it.domain == domain }
                                assertEquals(config.kind,MachinePortKind.ITEM)
                                val mode = when {
                                    sample["canInput"].asBoolean() && sample["canOutput"].asBoolean() -> MachinePortMode.BIDIRECTIONAL
                                    sample["canInput"].asBoolean() -> MachinePortMode.INPUT
                                    sample["canOutput"].asBoolean() -> MachinePortMode.OUTPUT
                                    else -> MachinePortMode.DISABLED
                                }
                                assertEquals(config.modes,List(6) { mode },id.toString()+":"+sample["name"].asText())
                                assertEquals(config.roles,List(6) { requireNotNull(roles[sample["name"].asText()]) })
                                assertEquals(control.snapshot(container)?.modes,energy.modes)
                            }
                            deliver(record["itemPorts"]["restored"])
                            val accepted = entity.portConfigurations()
                            while(network.take()!=null) { /* setup */ }
                            for (command in record["itemPorts"]["commands"]) {
                                val action = when(command["action"].asText()) { "LEFT" -> MachinePortAction.NEXT;"RIGHT" -> MachinePortAction.PREVIOUS;else -> MachinePortAction.DISABLE }
                                assertTrue(control.configure(container,domain,MachinePortSide.valueOf(command["side"].asText()),action))
                                val sent = network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:side_data");assertTrue(sent.rawData);assertEquals(sent.data,packet(command["packet"]))
                                assertSame(entity.portConfigurations(),accepted)
                            }
                            assertFalse(control.configure(container,ResourceLocation.of("test:unavailable"),MachinePortSide.FRONT,MachinePortAction.NEXT))
                            expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6),"config6" to intArrayOf(100)))) };assertSame(entity.portConfigurations(),accepted)
                            entity.updateNBT(mapOf("componentConfig" to mapOf("config6" to intArrayOf(1))))
                            assertFalse(control.configurations(container).any { it.domain == domain });assertNotNull(control.snapshot(container));assertFalse(control.configure(container,domain,MachinePortSide.TOP,MachinePortAction.NEXT))
                            deliver(record["itemPorts"]["restored"])
                            network.active = false;assertFalse(control.configure(container,domain,MachinePortSide.TOP,MachinePortAction.NEXT));network.active = true
                            session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                            assertFalse(control.configure(container,domain,MachinePortSide.TOP,MachinePortAction.NEXT));session.world[position] = block.states.default
                        }
                        session.player.items.opened = container;session.player.items.containers[1] = container
                        assertTrue(requireNotNull(container.portControl).configurations(container).isEmpty())
                        assertFalse(requireNotNull(container.portControl).configure(container,domain,MachinePortSide.TOP,MachinePortAction.NEXT))
                        session.player.items.opened = null;session.player.items.containers.remove(1)
                    }
                }
            }
        }
    }
}
