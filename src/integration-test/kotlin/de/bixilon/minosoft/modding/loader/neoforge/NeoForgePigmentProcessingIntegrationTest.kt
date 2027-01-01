/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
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

class NeoForgePigmentProcessingIntegrationTest {
    private val root: Path get() = Path.of(System.getenv("MINOSOFT_PIGMENT_FIXTURES") ?: throw SkipException("Set original chemical processor fixtures"))
    private fun records() = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["pigmentProcessing"].toList().also {assertEquals(it.size,3)}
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
                    lateinit var container: MachineContainer
                    NeoForgeMachineAdapter(target.catalog).register("test:chemical-state-menu").use {
                        assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container=session.player.items.opened as MachineContainer;run(container,network,entity)
                    }
                    assertNull(session.player.items.opened)
                    assertFalse(container.cycleConversion())
                    assertFalse(requireNotNull(container.portControl).configure(container,ResourceLocation.of("minecraft:item"),MachinePortSide.FRONT,MachinePortAction.NEXT))
                    assertFalse(requireNotNull(container.upgradeControl).open(container))
                }
            }
        }
    }
    private fun domain(family: String)=ResourceLocation.of(when(family){"item"->"minecraft:item";"fluid"->"minecraft:fluid";"energy"->"minosoft:electrical_energy";else->"mekanism:$family"})
    @Test fun `original pigment snapshots capacities subscriptions and invalid candidates are authoritative`() {
        for(record in records())for(first in listOf(true,false))withMachine(record){container,network,_ ->
            val session=container.session;val name=record["block"].asText().substringAfter(":");val mixing=name=="pigment_mixer";val painting=name=="painting_machine"
            fun deliver(sample: JsonNode){assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(sample)))}
            assertFalse(container.canControlConversion);deliver(record["initial"]);assertEquals(record["properties"].size(),if(mixing)17 else if(painting)15 else 14)
            deliver(record["seeded"]);val seeded=container.machineState.snapshot;assertEquals(seeded.energy?.value,12345678L.toBigInteger())
            assertEquals(seeded.chemicals.map {it.amount},if(mixing)listOf(111L,222L,333L) else listOf(123L))
            assertEquals(seeded.chemicals.map {it.capacity},if(mixing)listOf(1000L,1000L,2000L) else listOf(if(painting)15000L else 20000L))
            assertTrue(seeded.chemicals.all {it.domain.toString()=="mekanism:pigment"})
            assertEquals(seeded.chemicals.map {it.chemical.toString()},if(mixing)listOf("mekanism:red","mekanism:blue","mekanism:purple") else listOf(if(painting)"mekanism:purple" else "mekanism:red"))
            if(mixing){assertNull(seeded.progress);assertEquals(seeded.energyConsumptionPerTick,70000L.toBigInteger())}
            else {assertEquals(seeded.progress?.value,17L.toBigInteger());assertEquals(seeded.progress?.capacity,(if(painting)200L else 100L).toBigInteger());assertNull(seeded.energyConsumptionPerTick)}
            val bad=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(5);writeShort(3);writeVarLong(if(mixing)1001L else if(painting)15001L else 20001L)}.toArray()
            expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),bad)};assertSame(container.machineState.snapshot,seeded)
            deliver(record["seeded"]);assertEquals(container.machineState.snapshot.chemicals,seeded.chemicals)
            val upgrades=requireNotNull(container.upgradeControl);val ports=requireNotNull(container.portControl)
            if(first){assertTrue(ports.open(container));assertTrue(upgrades.open(container))}else{assertTrue(upgrades.open(container));assertTrue(ports.open(container))}
            while(network.take()!=null){}
            val branch=record["ejection"][if(first)"beforeUpgrades" else "afterUpgrades"];deliver(branch["combined"]);val combined=container.machineState.snapshot
            assertEquals(combined.upgrades?.entries?.map {it.installed},if(first)listOf(2,4,1) else listOf(1,2,1))
            for(value in branch["domains"]) {
                val domain=domain(value["family"].asText().lowercase());assertEquals(ports.toggleEjection(container,domain),value["canEject"].asBoolean())
                if(value["canEject"].asBoolean()){val sent=network.take() as ChannelC2SP;assertEquals(sent.data,packet(value["command"]))}else assertNull(network.take())
                assertSame(container.machineState.snapshot,combined)
            }
        }
    }
    @Test fun `original pigment ports preserve purpose independently of bidirectional permission`() {
        val roles=mapOf("NONE" to MachinePortRole.GENERAL,"INPUT" to MachinePortRole.INPUT,"OUTPUT" to MachinePortRole.OUTPUT,"INPUT_OUTPUT" to MachinePortRole.COMBINED,"ENERGY" to MachinePortRole.POWER_ITEM,"EXTRA" to MachinePortRole.AUXILIARY,"INPUT_1" to MachinePortRole.PRIMARY_INPUT,"INPUT_2" to MachinePortRole.SECONDARY_INPUT)
        var states=0;var commands=0
        for(record in records())withMachine(record){container,network,entity ->
            val session=container.session;assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
            val control=requireNotNull(container.portControl)
            val families=listOf("item" to record["itemPorts"])+record["materialPorts"].properties().map {it.key to it.value}
            assertEquals(control.configurations(container).size,3)
            for((family,original) in families) {
                val domain=domain(family)
                for(sample in original["states"]) {
                    assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(sample["packet"])))
                    val config=control.configurations(container).single {it.domain==domain}
                    val mode=when{sample["canInput"].asBoolean()&&sample["canOutput"].asBoolean()->MachinePortMode.BIDIRECTIONAL;sample["canInput"].asBoolean()->MachinePortMode.INPUT;sample["canOutput"].asBoolean()->MachinePortMode.OUTPUT;else->MachinePortMode.DISABLED}
                    assertEquals(config.modes,List(6){mode});assertEquals(config.roles,List(6){requireNotNull(roles[sample["name"].asText()])})
                    val copy=MekanismProcessorBlockEntity(session,entity.position,entity.state);copy.updateNBT(entity.toNbt());val restored=copy.portConfigurations().single {it.domain==domain};assertEquals(restored.modes,config.modes);assertEquals(restored.roles,config.roles);states++
                }
                val accepted=entity.portConfigurations();while(network.take()!=null){}
                for(command in original["commands"]) {
                    val action=when(command["action"].asText()){ "LEFT"->MachinePortAction.NEXT;"RIGHT"->MachinePortAction.PREVIOUS;else->MachinePortAction.DISABLE}
                    assertTrue(control.configure(container,domain,MachinePortSide.valueOf(command["side"].asText()),action));val sent=network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:side_data");assertEquals(sent.data,packet(command["packet"]));assertSame(entity.portConfigurations(),accepted);commands++
                }
                val key=when(family){"item"->"config6";"pigment"->"config4";else->error("Unexpected route family")}
                expectThrows(IllegalArgumentException::class.java){entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6),key to intArrayOf(42))))};assertSame(entity.portConfigurations(),accepted)
            }
        }
        assertEquals(states,26);assertEquals(commands,108)
    }
    @Test fun `pigment menus retain every native slot hit target without source UI`() {
        for(record in records())withMachine(record){container,network,_ ->
            assertTrue(ClientPayloadChannels.dispatch(container.session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
            val gui=de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482.01f,279.51f));gui::session.forceSet(container.session);gui.context::session.forceSet(container.session);gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue());gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply {load()});gui.resolutionUpdate=false
            val screen=de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineContainerScreen(gui,container);val mesh=de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement(screen)
            try {
                screen.tick();mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work();val layout=container.layout
                val center=(screen.size-de.bixilon.kmath.vec.vec2.f.Vec2f(layout.panelWidth.toFloat(),layout.panelHeight.toFloat()))/2f;val origin=de.bixilon.kmath.vec.vec2.f.Vec2f(maxOf(center.x,152f),center.y)
                for(slot in layout.visibleSlots){val hit=requireNotNull(screen.getAt(origin+de.bixilon.kmath.vec.vec2.f.Vec2f(slot.x+8f,slot.y+8f)));val items=hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement;assertEquals(requireNotNull(items.getAt(hit.second)).first.slotId,slot.id)}
                val size=screen.cache.data.size;mesh.prepareAsync();assertEquals(screen.cache.data.size,size);assertTrue(size>1000)
            }finally{mesh.unload()}
        }
    }
}
