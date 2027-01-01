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

class NeoForgeOreRefiningIntegrationTest {
    private val root: Path get() = Path.of(System.getenv("MINOSOFT_ORE_REFINING_FIXTURES") ?: throw SkipException("Set original chemical processor fixtures"))
    private fun records() = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["oreRefining"].toList().also {assertEquals(it.size,3)}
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
                    assertFalse(requireNotNull(container.portControl).configure(container,ResourceLocation.of("minecraft:item"),MachinePortSide.FRONT,MachinePortAction.NEXT))
                    assertFalse(requireNotNull(container.upgradeControl).open(container))
                }
            }
        }
    }
    @Test fun `original refining quantities merged families progress subscriptions and failed updates stay atomic`() {
        for(record in records())for(first in listOf(true,false))withMachine(record){container,network,_ ->
            val session=container.session;val name=record["block"].asText().substringAfter(':');val washer=name=="chemical_washer";val dissolution=name=="chemical_dissolution_chamber"
            assertEquals(record["properties"].size(),if(dissolution)20 else 17)
            fun deliver(sample: JsonNode){assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(sample)))}
            deliver(record["initial"]);assertTrue(container.machineState.snapshot.chemicals.all {it.amount==0L && it.capacity==10000L})
            deliver(record["seeded"]);var snapshot=container.machineState.snapshot
            assertEquals(snapshot.energy?.value,12345678L.toBigInteger())
            assertEquals(snapshot.chemicals.map {it.amount},if(washer)listOf(111L,222L) else if(dissolution)listOf(1024L,0L,0L,0L,333L) else listOf(0L,0L,0L,333L))
            if(washer){assertNull(snapshot.progress);assertEquals(snapshot.properties["energy_used"],70000L);assertEquals(snapshot.tanks.single().amount,1000L)}
            else {assertEquals(snapshot.progress?.value,17L.toBigInteger());assertEquals(snapshot.progress?.capacity,if(dissolution)100L.toBigInteger() else 200L.toBigInteger())}
            for(sample in record.path("mergedSamples")) {
                deliver(sample["packet"]);val outputs=container.machineState.snapshot.chemicals.drop(if(dissolution)1 else 0)
                assertEquals(outputs.count {it.amount>0},1);assertEquals(outputs[sample["family"].asInt()].amount,sample["amount"].asLong());assertEquals(outputs[sample["family"].asInt()].chemical.toString(),sample["chemical"].asText())
            }
            deliver(record["seeded"]);snapshot=container.machineState.snapshot
            val malformed=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(5);writeShort(3);writeVarLong(10001)}.toArray()
            expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),malformed)};assertSame(container.machineState.snapshot,snapshot)
            if(!washer) {
                val gases=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK"))).catalog.registries.getValue("mekanism:gas")
                val incompatible=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(10);writeShort(if(dissolution)4 else 3);writeByte(1);writeVarInt(gases.getValue("mekanism:hydrogen"));writeVarLong(1)}.toArray()
                expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),incompatible)};assertSame(container.machineState.snapshot,snapshot)
            }
            val upgrades=requireNotNull(container.upgradeControl);val ports=requireNotNull(container.portControl)
            if(first){assertTrue(ports.open(container));assertTrue(upgrades.open(container))}else{assertTrue(upgrades.open(container));assertTrue(ports.open(container))}
            while(network.take()!=null){}
            val branch=record["ejection"][if(first)"beforeUpgrades" else "afterUpgrades"];deliver(branch["combined"]);val combined=container.machineState.snapshot
            assertEquals(combined.upgrades?.entries?.map {it.installed},record["upgrades"]["types"].map {minOf(it["maximum"].asInt(),(it["ordinal"].asInt()+1)*(if(first)2 else 1))})
            assertEquals(combined.upgrades?.entries?.map {it.id.path},record["upgrades"]["types"].map {it["name"].asText()})
            for(value in branch["domains"]) {
                val domain=domain(value["family"].asText().lowercase())
                assertEquals(ports.toggleEjection(container,domain),value["canEject"].asBoolean())
                if(value["canEject"].asBoolean()) {val sent=network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:eject_configuration");assertEquals(sent.data,packet(value["command"]))}else assertNull(network.take())
                assertSame(container.machineState.snapshot,combined)
            }
        }
    }
    private fun domain(family: String)=ResourceLocation.of(when(family){"item"->"minecraft:item";"fluid"->"minecraft:fluid";"infusion"->"mekanism:infuse_type";"energy"->"minosoft:electrical_energy";else->"mekanism:$family"})
    @Test fun `all original refining port roles permissions commands and layouts normalize before native consumption`() {
        var states=0;var commands=0
        val roles=mapOf("NONE" to MachinePortRole.GENERAL,"INPUT" to MachinePortRole.INPUT,"OUTPUT" to MachinePortRole.OUTPUT,"INPUT_OUTPUT" to MachinePortRole.COMBINED,"ENERGY" to MachinePortRole.POWER_ITEM,"EXTRA" to MachinePortRole.AUXILIARY)
        for(record in records())withMachine(record){container,network,entity ->
            val session=container.session;val name=record["block"].asText().substringAfter(':');val count=if(name=="chemical_crystallizer")5 else 6
            assertEquals(container.layout.machineSlots,count);assertEquals(record["slots"].size(),count+36)
            assertEquals(container.layout.visibleSlots.map {it.id},(2 until count).toList())
            val expected=record["slots"].take(count).drop(2).map {
                val index=it["index"].asInt();val x=if(name=="chemical_washer" && index in 2..3)146 else it["x"].asInt()
                val y=if(name=="chemical_crystallizer" && index==3)31 else if(name=="chemical_washer" && index==2)82 else it["y"].asInt().coerceAtLeast(18)
                listOf(index,x,y)
            }
            assertEquals(container.layout.visibleSlots.map {listOf(it.id,it.x,it.y)},expected)
            assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
            val control=requireNotNull(container.portControl)
            val families=listOf("item" to record["itemPorts"])+record["materialPorts"].properties().map {it.key to it.value}.toList()
            assertEquals(control.configurations(container).size,families.size+1)
            for((family,original) in families) {
                val domain=domain(family)
                for(sample in original["states"]) {
                    assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(sample["packet"])))
                    val config=control.configurations(container).single {it.domain==domain}
                    val mode=when{sample["canInput"].asBoolean() && sample["canOutput"].asBoolean()->MachinePortMode.BIDIRECTIONAL;sample["canInput"].asBoolean()->MachinePortMode.INPUT;sample["canOutput"].asBoolean()->MachinePortMode.OUTPUT;else->MachinePortMode.DISABLED}
                    assertEquals(config.modes,List(6){mode},"$name:$family:"+sample["name"].asText());assertEquals(config.roles,List(6){requireNotNull(roles[sample["name"].asText()])})
                    val copy=MekanismProcessorBlockEntity(session,entity.position,entity.state);copy.updateNBT(entity.toNbt());val restored=copy.portConfigurations().single {it.domain==domain};assertEquals(restored.modes,config.modes);assertEquals(restored.roles,config.roles);states++
                }
                val accepted=entity.portConfigurations();while(network.take()!=null){}
                for(command in original["commands"]) {
                    val action=when(command["action"].asText()){ "LEFT"->MachinePortAction.NEXT;"RIGHT"->MachinePortAction.PREVIOUS;else->MachinePortAction.DISABLE}
                    assertTrue(control.configure(container,domain,MachinePortSide.valueOf(command["side"].asText()),action));val sent=network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:side_data");assertEquals(sent.data,packet(command["packet"]));assertSame(entity.portConfigurations(),accepted);commands++
                }
                val key=when(family){"item"->"config6";"fluid"->"config1";"gas"->"config2";"infusion"->"config3";"pigment"->"config4";else->"config5"}
                expectThrows(IllegalArgumentException::class.java){entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6),key to intArrayOf(42))))};assertSame(entity.portConfigurations(),accepted)
            }
        }
        assertEquals(states,40);assertEquals(commands,234)
    }
    @Test fun `refining slots and access tab fit the native viewport without gauge interception`() {
        for(record in records())withMachine(record){container,_,_ ->
            assertTrue(ClientPayloadChannels.dispatch(container.session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
            val gui=de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482.01f,279.51f))
            gui::session.forceSet(container.session)
            gui.context::session.forceSet(container.session)
            gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue())
            gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply {load()})
            gui.resolutionUpdate=false
            val screen=de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineContainerScreen(gui,container)
            val mesh=de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement(screen)
            try {
                screen.tick();mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work()
                val layout=container.layout
                val centered=(screen.size-de.bixilon.kmath.vec.vec2.f.Vec2f(layout.panelWidth.toFloat(),layout.panelHeight.toFloat()))/2f
                val origin=de.bixilon.kmath.vec.vec2.f.Vec2f(maxOf(centered.x,152f),centered.y)
                for(slot in layout.visibleSlots) {
                    val point=origin+de.bixilon.kmath.vec.vec2.f.Vec2f(slot.x+8f,slot.y+8f)
                    val hit=requireNotNull(screen.getAt(point))
                    val items=hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement
                    assertEquals(requireNotNull(items.getAt(hit.second)).first.slotId,slot.id)
                }
                val accessPoint=origin+de.bixilon.kmath.vec.vec2.f.Vec2f(layout.panelWidth+5f,-21f)
                val access=requireNotNull(screen.getAt(accessPoint)).first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
                assertTrue(origin.x+layout.panelWidth+4f+access.size.x<=screen.size.x,"Access tab must fit alongside the complete native machine")
                assertTrue(screen.cache.data.size>1000)
            } finally {mesh.unload()}
        }
    }

}
