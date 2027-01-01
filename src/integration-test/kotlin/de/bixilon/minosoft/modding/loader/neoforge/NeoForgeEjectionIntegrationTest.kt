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

class NeoForgeEjectionIntegrationTest {
    @Test fun `original automatic output subscriptions compose with upgrades in either order and await acknowledgement`() {
        val root = Path.of(System.getenv("MINOSOFT_EJECTION_FIXTURES") ?: throw SkipException("Set original ejection fixtures"))
        val manifest = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))
        val records = manifest["factories"].toList() + manifest["machines"].filter { it.has("ejection") }
        assertEquals(records.size,45)
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact source pack")))
        IT.VERSION
        val session = createSession(worldSize = 1,version = "1.20.4");val network = session.connection as TestNetwork;network.active = true
        val position = BlockPosition(0,0,0)
        val domains = mapOf("ENERGY" to de.bixilon.minosoft.modding.api.energy.EnergyUnits.ELECTRICAL,"ITEM" to ResourceLocation.of("minecraft:item"),"FLUID" to ResourceLocation.of("minecraft:fluid"),"GAS" to ResourceLocation.of("mekanism:gas"),"INFUSION" to ResourceLocation.of("mekanism:infuse_type"))
        var subscriptions = 0;var toggles = 0;var booleans = 0
        fun packet(receipt: JsonNode): ByteArray {
            val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()));assertEquals(bytes.size,receipt["bytes"].asInt())
            assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes
        }
        fun deliver(receipt: JsonNode) { assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(receipt))) }
        MekanismProcessorBlockEntity.register("test:eject-hosts").use {
            SessionContentBridge.register("test:eject-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                MekanismTileUpdates.register("test:eject-wire").use {
                    for (record in records) for(order in listOf("beforeUpgrades","afterUpgrades")) {
                        while(network.take()!=null) { /* prior menu */ }
                        val id = ResourceLocation.of(record["block"].asText());val block = requireNotNull(session.registries.block[id]);session.world[position] = block.states.default
                        requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap())
                        val menu = if(id.path.endsWith("_factory")) "mekanism:factory" else id.toString()
                        val opening = OutByteBuffer().apply { writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(menu));writeByte(8);writeShort(4);writeBareByteArray("Port".encodeToByteArray());writeVarInt(8);writeLong(0L) }.toArray()
                        val adapter = NeoForgeMachineAdapter(target.catalog);lateinit var container: MachineContainer
                        adapter.register("test:eject-menu",cubeTier = { _,_ -> error("No cube") }).use {
                            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container = session.player.items.opened as MachineContainer
                            val control = requireNotNull(container.portControl);val upgrades = requireNotNull(container.upgradeControl)
                            assertFalse(control.open(container))
                            deliver(record["initial"])
                            assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(record["itemPorts"]["initial"])))
                            val sample = record["ejection"][order]
                            if(order == "afterUpgrades") { assertTrue(upgrades.open(container));deliver(record["upgrades"]["initial"]) }
                            while(network.take()!=null) { /* upgrade selection and tracking */ }
                            assertTrue(control.open(container));subscriptions++
                            val tracking = network.take() as ChannelC2SP;assertEquals(tracking.channel.toString(),"mekanism:gui_interact")
                            assertEquals(tracking.data,OutByteBuffer().apply { writeVarInt(2);writeVarInt(2);writeLong(0L);writeVarInt(1) }.toArray())
                            assertFalse(control.open(container));assertNull(network.take())
                            for(domain in domains.values) assertFalse(control.toggleEjection(container,domain))
                            deliver(sample["initial"])
                            for(definition in sample["domains"]) {
                                booleans++
                                val domain = domains.getValue(definition["family"].asText());val canEject = definition["canEject"].asBoolean()
                                assertEquals(control.ejection(container,domain),if(canEject) definition["initial"].asBoolean() else null,id.toString()+":"+domain)
                                val accepted = container.machineState.snapshot
                                assertEquals(control.toggleEjection(container,domain),canEject)
                                if(canEject) {
                                    toggles++;val sent = network.take() as ChannelC2SP
                                    assertEquals(sent.channel.toString(),"mekanism:eject_configuration");assertTrue(sent.rawData);assertEquals(sent.data,packet(definition["command"]))
                                } else assertNull(network.take())
                                assertSame(container.machineState.snapshot,accepted)
                            }
                            for(enabled in listOf(false,true)) {
                                deliver(sample[if(enabled) "enabled" else "disabled"])
                                for(definition in sample["domains"]) {
                                    val domain = domains.getValue(definition["family"].asText())
                                    assertEquals(control.ejection(container,domain),if(definition["canEject"].asBoolean()) enabled else null)
                                }
                            }
                            val accepted = container.machineState.snapshot
                            val malformed = OutByteBuffer().apply { writeByte(1);writeVarInt(1);writeVarInt(0);writeShort(sample["startIndex"].asInt());writeByte(2) }.toArray()
                            expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),malformed) };assertSame(container.machineState.snapshot,accepted)
                            if(order == "beforeUpgrades") {
                                assertTrue(upgrades.open(container));deliver(sample["upgrades"]["initial"])
                                while(network.take()!=null) { /* upgrade selection and tracking */ }
                            }
                            deliver(sample["combined"]);assertNotNull(container.machineState.snapshot.upgrades)
                            assertNotNull(container.machineState.snapshot.ejection)
                            network.active = false;assertFalse(control.toggleEjection(container,ResourceLocation.of("minecraft:item")));network.active = true
                            session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                            assertFalse(control.toggleEjection(container,ResourceLocation.of("minecraft:item")))
                        }
                        session.player.items.opened = container;session.player.items.containers[1] = container
                        assertFalse(requireNotNull(container.portControl).open(container))
                        assertNull(requireNotNull(container.portControl).ejection(container,ResourceLocation.of("minecraft:item")))
                        assertFalse(requireNotNull(container.portControl).toggleEjection(container,ResourceLocation.of("minecraft:item")))
                        session.player.items.opened = null;session.player.items.containers.remove(1)
                    }
                }
            }
        }
        assertEquals(subscriptions,90);assertEquals(toggles,92);assertEquals(booleans,224)
    }
    @Test fun `concurrent routing and upgrade subscriptions preserve schema allocation order on the wire`() {
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact source pack")))
        IT.VERSION
        val session = createSession(worldSize = 1,version = "1.20.4");val network = session.connection as TestNetwork;network.active = true
        val position = BlockPosition(0,0,0);val id = ResourceLocation.of("mekanism:energized_smelter")
        MekanismProcessorBlockEntity.register("test:ordering-host").use {
            SessionContentBridge.register("test:ordering-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                session.world[position] = requireNotNull(session.registries.block[id]).states.default
                requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap())
                val layout = de.bixilon.minosoft.data.container.machine.MachineLayout(1,listOf(de.bixilon.minosoft.data.container.machine.MachineSlot(0,50,31)))
                val container = MachineContainer(session,MachineContainer.type(id,layout),de.bixilon.minosoft.data.text.TextComponent("Order"),1,layout,position,blockIdentifier = id)
                container.machineState.update(de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot(1))
                session.player.items.opened = container;session.player.items.containers[1] = container
                val entered = java.util.concurrent.CountDownLatch(1);val release = java.util.concurrent.CountDownLatch(1)
                val attempted = java.util.concurrent.CountDownLatch(1);val ejectionEntered = java.util.concurrent.CountDownLatch(1)
                val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
                try {
                    val owns: (MachineContainer) -> Boolean = { it === container }
                    val beginUpgrades: (MachineContainer,Any) -> Boolean = { _,_ -> entered.countDown();check(release.await(5,java.util.concurrent.TimeUnit.SECONDS));true }
                    val beginEjection: (MachineContainer,Any) -> Boolean = { _,_ -> ejectionEntered.countDown();true }
                    val type = Class.forName("de.bixilon.minosoft.modding.loader.neoforge.MekanismMachineCommands")
                    val owner = type.constructors.single { it.parameterCount == 3 }.newInstance(owns,beginUpgrades,beginEjection) as AutoCloseable
                    val upgrades = type.getMethod("getUpgrades").invoke(owner) as de.bixilon.minosoft.data.container.machine.MachineUpgradeControl
                    val ports = type.getMethod("getPorts").invoke(owner) as de.bixilon.minosoft.data.container.machine.MachinePortControl
                    owner.use {
                        while(network.take()!=null) { /* setup */ }
                        val upgrade = pool.submit<Boolean> { upgrades.open(container) }
                        assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS))
                        val ejection = pool.submit<Boolean> { attempted.countDown();ports.open(container) }
                        try {
                            assertTrue(attempted.await(2,java.util.concurrent.TimeUnit.SECONDS))
                            assertFalse(ejectionEntered.await(100,java.util.concurrent.TimeUnit.MILLISECONDS),"A second schema extension must wait until the first subscription is sent")
                        } finally { release.countDown() }
                        assertTrue(upgrade.get(2,java.util.concurrent.TimeUnit.SECONDS));assertTrue(ejection.get(2,java.util.concurrent.TimeUnit.SECONDS))
                        assertEquals((network.take() as ChannelC2SP).channel.toString(),"mekanism:window_select")
                        for(interaction in listOf(3,2)) {
                            val sent = network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:gui_interact")
                            assertEquals(sent.data,OutByteBuffer().apply { writeVarInt(2);writeVarInt(interaction);writeLong(0L);writeVarInt(if(interaction == 3) 2 else 1) }.toArray())
                        }
                        assertNull(network.take())
                    }
                } finally { release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(2,java.util.concurrent.TimeUnit.SECONDS)) }
                session.player.items.opened = null;session.player.items.containers.remove(1)
            }
        }
    }

}
