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

class NeoForgeChemicalProcessingIntegrationTest {
    private val root: Path get() = Path.of(System.getenv("MINOSOFT_CHEMICAL_PROCESSING_FIXTURES") ?: throw SkipException("Set original chemical processor fixtures"))
    private fun records() = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["chemicalProcessors"].toList().also {assertEquals(it.size,2)}
    private fun packet(receipt: JsonNode): ByteArray {
        val bytes=Files.readAllBytes(root.resolve(receipt["file"].asText()));assertEquals(bytes.size,receipt["bytes"].asInt())
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes
    }
    private fun withMachine(record: JsonNode, run: (MachineContainer,TestNetwork,MekanismProcessorBlockEntity)->Unit) {
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact pack")))
        IT.VERSION;val session=createSession(worldSize=1,version="1.20.4");val network=session.connection as TestNetwork;network.active=true
        val position=BlockPosition(0,0,0);val id=ResourceLocation.of(record["block"].asText())
        MekanismProcessorBlockEntity.register("test:chemical-state-hosts").use {
            SessionContentBridge.register("test:chemical-state-content",target.content){it===session}.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                val block=requireNotNull(session.registries.block[id]);session.world[position]=block.states.default
                val entity=requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismProcessorBlockEntity
                val opening=OutByteBuffer().apply {writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(id.toString()));writeByte(8);writeShort(4);writeBareByteArray("Chem".encodeToByteArray());writeVarInt(8);writeLong(0L)}.toArray()
                MekanismTileUpdates.register("test:chemical-state-tiles").use {
                    assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(record["itemPorts"]["initial"])))
                    NeoForgeMachineAdapter(target.catalog).register("test:chemical-state-menu").use {
                        assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));run(session.player.items.opened as MachineContainer,network,entity)
                    }
                }
            }
        }
    }
    @Test fun `original chemical processors retain quantities progress upgrade ejection ordering and reject bad state`() {
        for(record in records())for(first in listOf(true,false))withMachine(record) {container,network,_ ->
            val session=container.session;val mixing=record["block"].asText()=="mekanism:chemical_infuser"
            assertEquals(record["properties"].size(),if(mixing)17 else 14)
            fun deliver(sample: JsonNode) {assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(sample)))}
            deliver(record["initial"]);val initial=container.machineState.snapshot
            assertEquals(initial.chemicals.size,if(mixing)3 else 1);assertTrue(initial.chemicals.all {it.amount==0L && it.capacity==10_000L})
            deliver(record["seeded"]);val seeded=container.machineState.snapshot;assertEquals(seeded.energy?.value,12345678L.toBigInteger())
            assertEquals(seeded.chemicals.map {it.amount},if(mixing)listOf(111L,222L,333L) else listOf(123L))
            assertEquals(seeded.chemicals.map {it.chemical.toString()},if(mixing)listOf("mekanism:sulfur_dioxide","mekanism:oxygen","mekanism:sulfur_trioxide") else listOf("mekanism:sulfur_dioxide"))
            if(mixing) {assertNull(seeded.progress);assertEquals(seeded.properties["energy_used"],70000L)} else {assertEquals(seeded.progress?.value,17L.toBigInteger());assertEquals(seeded.progress?.capacity,100L.toBigInteger())}
            val bad=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(5);writeShort(3);writeVarLong(10_001)}.toArray()
            expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),bad)};assertSame(container.machineState.snapshot,seeded)
            val upgrades=requireNotNull(container.upgradeControl);val ports=requireNotNull(container.portControl)
            if(first){assertTrue(ports.open(container));assertTrue(upgrades.open(container))} else {assertTrue(upgrades.open(container));assertTrue(ports.open(container))}
            while(network.take()!=null){}
            val branch=record["ejection"][if(first)"beforeUpgrades" else "afterUpgrades"];deliver(branch["combined"])
            val combined=container.machineState.snapshot;assertEquals(combined.upgrades?.entries?.map {it.installed},if(first)listOf(2,4,1) else listOf(1,2,1));assertEquals(combined.ejection?.enabled?.size,2)
            assertEquals(combined.upgrades?.entries?.map {it.id.path},record["upgrades"]["types"].map {it["name"].asText()})
            for(v in branch["domains"])if(v["canEject"].asBoolean()) {
                val domain=ResourceLocation.of(if(v["family"].asText()=="GAS")"mekanism:gas" else "minecraft:item")
                assertEquals(combined.ejection?.enabled?.get(domain),true)
                assertTrue(ports.toggleEjection(container,domain));val sent=network.take() as ChannelC2SP;assertEquals(sent.data,packet(v["command"]));assertSame(container.machineState.snapshot,combined)
            }
        }
    }
    @Test fun `chemical machine menus and all original item gas routes use native controls with owned retirement`() {
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact pack")))
        IT.VERSION;val session=createSession(worldSize=1,version="1.20.4");val network=session.connection as TestNetwork;network.active=true
        val position=BlockPosition(0,0,0)
        val role=mapOf("NONE" to MachinePortRole.GENERAL,"INPUT" to MachinePortRole.INPUT,"INPUT_1" to MachinePortRole.PRIMARY_INPUT,"INPUT_2" to MachinePortRole.SECONDARY_INPUT,"OUTPUT" to MachinePortRole.OUTPUT,"INPUT_OUTPUT" to MachinePortRole.COMBINED,"ENERGY" to MachinePortRole.POWER_ITEM)
        var count=0;var commands=0
        MekanismProcessorBlockEntity.register("test:chemical-hosts").use {
            SessionContentBridge.register("test:chemical-content",target.content){it===session}.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                MekanismTileUpdates.register("test:chemical-tiles").use {
                    for(record in records()) {
                        val id=ResourceLocation.of(record["block"].asText());val block=requireNotNull(session.registries.block[id]);session.world[position]=block.states.default
                        val entity=requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismProcessorBlockEntity
                        val opening=OutByteBuffer().apply {writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(id.toString()));writeByte(8);writeShort(4);writeBareByteArray("Chem".encodeToByteArray());writeVarInt(8);writeLong(0L)}.toArray()
                        lateinit var container: MachineContainer
                        NeoForgeMachineAdapter(target.catalog).register("test:chemical-menu").use {
                            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container=session.player.items.opened as MachineContainer
                            val slots=record["slots"].takeWhile {it["index"].asInt()<(if(id==ResourceLocation.of("mekanism:chemical_infuser"))6 else 5)}.drop(2)
                            assertEquals(container.layout.visibleSlots.map {listOf(it.id,it.x,it.y)},slots.map {listOf(it["index"].asInt(),it["x"].asInt(),it["y"].asInt().coerceAtLeast(18))})
                            assertEquals(record["slots"].size(),container.layout.machineSlots+36)
                            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
                            val control=requireNotNull(container.portControl)
                            for((domain,original) in listOf(ResourceLocation.of("minecraft:item") to record["itemPorts"],ResourceLocation.of("mekanism:gas") to record["materialPorts"]["gas"])) {
                                for(sample in original["states"]) {
                                    count++;assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(sample["packet"])))
                                    val config=control.configurations(container).single {it.domain==domain}
                                    val mode=when {sample["canInput"].asBoolean() && sample["canOutput"].asBoolean()->MachinePortMode.BIDIRECTIONAL;sample["canInput"].asBoolean()->MachinePortMode.INPUT;sample["canOutput"].asBoolean()->MachinePortMode.OUTPUT;else->MachinePortMode.DISABLED}
                                    assertEquals(config.modes,List(6){mode});assertEquals(config.roles,List(6){requireNotNull(role[sample["name"].asText()])})
                                    val copy=MekanismProcessorBlockEntity(session,position,block.states.default);copy.updateNBT(entity.toNbt());assertEquals(copy.portConfigurations().single {it.domain==domain}.roles,config.roles)
                                }
                                val accepted=entity.portConfigurations();while(network.take()!=null){}
                                for(command in original["commands"]) {
                                    val action=when(command["action"].asText()){ "LEFT"->MachinePortAction.NEXT;"RIGHT"->MachinePortAction.PREVIOUS;else->MachinePortAction.DISABLE}
                                    assertTrue(control.configure(container,domain,MachinePortSide.valueOf(command["side"].asText()),action));val sent=network.take() as ChannelC2SP
                                    assertEquals(sent.channel.toString(),"mekanism:side_data");assertEquals(sent.data,packet(command["packet"]));assertSame(entity.portConfigurations(),accepted);commands++
                                }
                            }
                            val accepted=entity.portConfigurations();expectThrows(IllegalArgumentException::class.java){entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6),"config2" to intArrayOf(42))))};assertSame(entity.portConfigurations(),accepted)
                        }
                        assertNull(session.player.items.opened);assertFalse(requireNotNull(container.portControl).configure(container,ResourceLocation.of("mekanism:gas"),MachinePortSide.TOP,MachinePortAction.NEXT))
                    }
                }
            }
        }
        assertEquals(count,18);assertEquals(commands,72)
    }
}
