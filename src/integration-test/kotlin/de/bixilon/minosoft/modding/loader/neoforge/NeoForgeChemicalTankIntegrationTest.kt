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

class NeoForgeChemicalTankIntegrationTest {
    @Test fun `all original merged chemical tanks preserve wide quantities typed routes disposal and ownership`() {
        val root = Path.of(System.getenv("MINOSOFT_CHEMICAL_TANK_FIXTURES") ?: throw SkipException("Set original chemical tank fixtures"))
        val manifest = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))
        val records = manifest["chemicalTanks"].toList();assertEquals(records.size,5)
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact source pack")))
        IT.VERSION
        val session = createSession(worldSize = 1,version = "1.20.4");val network = session.connection as TestNetwork;network.active = true
        val position = BlockPosition(0,0,0)
        val domains = mapOf("gas" to "mekanism:gas","infusion" to "mekanism:infuse_type","pigment" to "mekanism:pigment","slurry" to "mekanism:slurry","item" to "minecraft:item")
        var samples = 0;var routes = 0;var commands = 0;var toggles = 0
        fun packet(receipt: JsonNode): ByteArray {
            val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()));assertEquals(bytes.size,receipt["bytes"].asInt())
            assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes
        }
        fun deliver(receipt: JsonNode) { assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(receipt))) }
        fun update(bytes: ByteArray) { ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),bytes) }
        MekanismProcessorBlockEntity.register("test:chemical-tank-hosts").use {
            SessionContentBridge.register("test:chemical-tank-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                MekanismTileUpdates.register("test:chemical-tank-wire").use {
                    MekanismChemicalTankConfigurations().use { tiers ->
                        for (record in records) {
                            while(network.take()!=null) { /* previous menu */ }
                            val id = ResourceLocation.of(record["block"].asText());val block = requireNotNull(session.registries.block[id]);session.world[position] = block.states.default
                            val host = requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismProcessorBlockEntity
                            val opening = OutByteBuffer().apply { writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue("mekanism:chemical_tank"));writeByte(8);writeShort(4);writeBareByteArray("Tank".encodeToByteArray());writeVarInt(8);writeLong(0L) }.toArray()
                            val adapter = NeoForgeMachineAdapter(target.catalog);lateinit var container: MachineContainer
                            adapter.register("test:chemical-tank-menu",cubeTier = { _,_ -> error("No cube") },fluidCapacity = { _,_ -> error("No fluid tank") },chemicalCapacity = tiers::capacity).use {
                                if(id.path == "basic_chemical_tank") {
                                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening) }
                                    assertNull(session.player.items.opened)
                                    tiers.accept(session,NeoForgeConfigPayload(MekanismChemicalTankConfigurations.FILE_NAME,Files.readAllBytes(root.resolve("tiers.toml"))))
                                }
                                assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container = session.player.items.opened as MachineContainer
                                val control = requireNotNull(container.portControl);val capacity = record["capacity"].asLong();val creative = id.path == "creative_chemical_tank"
                                assertEquals(record["properties"].size(),8);assertEquals(record["slots"].size(),43)
                                assertEquals(container.layout.equipmentSlots.map { it.id },(38..42).toList());assertNull(container.upgradeControl)
                                assertEquals(container.canControlResourceDisposal,!creative);assertFalse(container.cycleResourceDisposal())
                                deliver(record["initial"]);assertNull(container.machineState.snapshot.energy);assertEquals(container.machineState.snapshot.chemicals.size,4)
                                for(sample in record["samples"]) {
                                    samples++;deliver(sample["packet"])
                                    val chemical = container.machineState.snapshot.chemicals.single { it.amount > 0L }
                                    assertEquals(chemical.domain.toString(),domains.getValue(sample["family"].asText()));assertEquals(chemical.chemical.toString(),sample["chemical"].asText())
                                    assertEquals(chemical.amount,sample["amount"].asLong(),id.toString()+":"+sample["family"].asText()+":amount")
                                    assertEquals(chemical.capacity,capacity,id.toString()+":capacity")
                                    val index = 3 + listOf("gas","infusion","pigment","slurry").indexOf(sample["family"].asText())
                                    update(OutByteBuffer().apply { writeByte(1);writeVarInt(1);writeVarInt(5);writeShort(index);writeVarLong(3) }.toArray())
                                    assertEquals(container.machineState.snapshot.chemicals.single { it.amount > 0L }.amount,3L)
                                }
                                deliver(record["emptied"]);val accepted = container.machineState.snapshot
                                val mixed = OutByteBuffer().apply {
                                    writeByte(1);writeVarInt(2)
                                    for((type,index,registry) in listOf(Triple(10,3,"mekanism:gas"),Triple(11,4,"mekanism:infuse_type"))) {
                                        writeVarInt(type);writeShort(index);writeByte(1);writeVarInt(target.catalog.registries.getValue(registry).getValue(if(index == 3) "mekanism:hydrogen" else "mekanism:carbon"));writeVarLong(1)
                                    }
                                }.toArray()
                                expectThrows(IllegalArgumentException::class.java) { update(mixed) };assertSame(container.machineState.snapshot,accepted)
                                val negative = OutByteBuffer().apply { writeByte(1);writeVarInt(1);writeVarInt(5);writeShort(3);writeVarLong(-1L) }.toArray()
                                expectThrows(IllegalArgumentException::class.java) { update(negative) };assertSame(container.machineState.snapshot,accepted)
                                for(mode in record["modes"]) {
                                    assertEquals(container.cycleResourceDisposal(),!creative)
                                    if(!creative) { val sent = network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:gui_interact");assertEquals(sent.data,packet(record["disposalCommand"])) }
                                    deliver(mode["packet"])
                                    assertEquals(container.machineState.snapshot.resourceDisposalMode?.ordinal,if(creative) null else mode["value"].asInt())
                                }
                                assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(record["itemPorts"]["initial"])))
                                assertEquals(control.configurations(container).size,5);assertNull(control.snapshot(container))
                                val families = record["materialPorts"].properties().associate { it.key to it.value } + ("item" to record["itemPorts"])
                                for((family,original) in families) {
                                    val domain = ResourceLocation.of(domains.getValue(family))
                                    for(state in original["states"]) {
                                        routes++;assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(state["packet"])))
                                        val config = control.configurations(container).single { it.domain == domain }
                                        val expected = if(state["canInput"].asBoolean()) { if(state["canOutput"].asBoolean()) MachinePortMode.BIDIRECTIONAL else MachinePortMode.INPUT } else if(state["canOutput"].asBoolean()) MachinePortMode.OUTPUT else MachinePortMode.DISABLED
                                        assertEquals(config.modes,List(6) { expected })
                                    }
                                    assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(original["restored"])))
                                    for(command in original["commands"]) {
                                        commands++;val action = when(command["action"].asText()) { "LEFT" -> MachinePortAction.NEXT;"RIGHT" -> MachinePortAction.PREVIOUS;else -> MachinePortAction.DISABLE }
                                        assertTrue(control.configure(container,domain,MachinePortSide.valueOf(command["side"].asText()),action))
                                        val sent = network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:side_data");assertEquals(sent.data,packet(command["packet"]))
                                    }
                                }
                                val ejection = record["ejection"]["beforeUpgrades"]
                                assertTrue(control.open(container));assertNotNull(network.take());deliver(ejection["initial"])
                                for(definition in ejection["domains"]) {
                                    val family = definition["family"].asText().lowercase();val domain = ResourceLocation.of(domains.getValue(family));val canEject = definition["canEject"].asBoolean()
                                    assertEquals(control.toggleEjection(container,domain),canEject)
                                    if(canEject) {toggles++;val sent = network.take() as ChannelC2SP;assertEquals(sent.data,packet(definition["command"]))}
                                }
                                val hostAccepted = host.portConfigurations()
                                expectThrows(IllegalArgumentException::class.java) { host.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6)))) };assertSame(host.portConfigurations(),hostAccepted)
                                session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                                assertFalse(container.cycleResourceDisposal());assertFalse(control.toggleEjection(container,ResourceLocation.of("mekanism:gas")))
                            }
                            assertFalse(container.cycleResourceDisposal());assertNull(session.player.items.opened)
                        }
                    }
                }
            }
        }
        assertEquals(samples,40);assertEquals(routes,100);assertEquals(commands,450);assertEquals(toggles,20)
    }
}
