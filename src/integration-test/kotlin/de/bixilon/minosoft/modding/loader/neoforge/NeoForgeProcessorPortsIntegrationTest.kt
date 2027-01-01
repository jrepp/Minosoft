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
import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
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

class NeoForgeProcessorPortsIntegrationTest {
    @Test fun `all forty five original processors and factories expose acknowledged energy sides and exact original commands`() {
        val root = Path.of(System.getenv("MINOSOFT_PROCESSOR_PORT_FIXTURES") ?: throw SkipException("Set original processor-port fixtures"))
        val manifest = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))
        val records = manifest["factories"].toList() + manifest["machines"].filter { it.has("energyPorts") }
        assertEquals(records.size,45)
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact source pack")))
        IT.VERSION
        val session = createSession(worldSize = 1,version = "1.20.4")
        val network = session.connection as TestNetwork;network.active = true
        val position = BlockPosition(0,0,0)
        fun packet(receipt: JsonNode): ByteArray {
            val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()))
            assertEquals(bytes.size,receipt["bytes"].asInt())
            assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText())
            return bytes
        }
        MekanismProcessorBlockEntity.register("test:processor-hosts").use {
            expectThrows(IllegalArgumentException::class.java) { MekanismProcessorBlockEntity.register("test:duplicate-hosts") }
            SessionContentBridge.register("test:processor-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                MekanismTileUpdates.register("test:processor-wire").use {
                    for (record in records) {
                        val id = ResourceLocation.of(record["block"].asText())
                        val block = requireNotNull(session.registries.block[id]);session.world[position] = block.states.default
                        val entity = requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismProcessorBlockEntity
                        val menu = if (id.path.endsWith("_factory")) "mekanism:factory" else id.toString()
                        val opening = OutByteBuffer().apply {
                            writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(menu))
                            writeByte(8);writeShort(4);writeBareByteArray("Port".encodeToByteArray());writeVarInt(8);writeLong(0L)
                        }.toArray()
                        val adapter = NeoForgeMachineAdapter(target.catalog)
                        lateinit var container: MachineContainer
                        adapter.register("test:processor-menu",cubeTier = { _,_ -> error("No cube in fixture") }).use {
                            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening))
                            container = session.player.items.opened as MachineContainer
                            val ports = requireNotNull(container.portControl)
                            assertNull(ports.snapshot(container));assertFalse(ports.configure(container,MachinePortSide.BOTTOM,MachinePortAction.NEXT))
                            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
                            assertNull(ports.snapshot(container))
                            fun update(key: String) { assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(record["energyPorts"][key]))) }
                            update("initial")
                            val initial = requireNotNull(ports.snapshot(container));assertEquals(initial.modes,List(6) { MachinePortMode.INPUT })
                            while (network.take()!=null) { /* setup */ }
                            for ((index,command) in record["energyPorts"]["commands"].withIndex()) {
                                assertTrue(ports.configure(container,MachinePortSide.BOTTOM,MachinePortAction.entries[index]))
                                val sent = network.take() as ChannelC2SP
                                assertEquals(sent.channel.toString(),"mekanism:side_data");assertTrue(sent.rawData)
                                assertEquals(sent.data,packet(command["packet"]));assertSame(ports.snapshot(container),initial)
                            }
                            update("disabled");assertEquals(requireNotNull(ports.snapshot(container)).modes,List(5) { MachinePortMode.INPUT }+MachinePortMode.DISABLED)
                            update("restored");val accepted = requireNotNull(ports.snapshot(container));assertEquals(accepted.modes,initial.modes)
                            for (bad in listOf(mapOf("componentConfig" to mapOf("config0" to IntArray(7))),mapOf("componentConfig" to mapOf("config0" to intArrayOf(1,1,1,1,1,4))),mapOf("componentConfig" to mapOf("config0" to listOf(1))))) {
                                expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(bad) };assertSame(ports.snapshot(container),accepted)
                            }
                            entity.updateNBT(mapOf("componentConfig" to mapOf("config5" to IntArray(6))))
                            assertSame(ports.snapshot(container),accepted)
                            entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to intArrayOf(1))))
                            assertNull(ports.snapshot(container));assertFalse(ports.configure(container,MachinePortSide.BOTTOM,MachinePortAction.NEXT))
                            update("restored")
                            network.active = false;assertFalse(ports.configure(container,MachinePortSide.BOTTOM,MachinePortAction.NEXT));network.active = true
                            session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                            assertFalse(ports.configure(container,MachinePortSide.BOTTOM,MachinePortAction.NEXT));session.world[position] = block.states.default
                        }
                        session.player.items.opened = container;session.player.items.containers[1] = container
                        assertFalse(requireNotNull(container.portControl).configure(container,MachinePortSide.BOTTOM,MachinePortAction.NEXT))
                        session.player.items.opened = null;session.player.items.containers.remove(1)
                    }
                }
            }
        }
        assertFalse(ContentBlockEntities.contains(ResourceLocation.of("mekanism:energized_smelter")))
    }
}
