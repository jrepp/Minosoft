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

class NeoForgeConversionReactionIntegrationTest {
    private val root: Path get() = Path.of(System.getenv("MINOSOFT_CONVERSION_REACTION_FIXTURES") ?: throw SkipException("Set original chemical processor fixtures"))
    private fun records() = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["conversionReaction"].toList().also {assertEquals(it.size,2)}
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
    @Test fun `original conversion reaction snapshots commands dynamic recipes subscriptions and rejection are authoritative`() {
        for(record in records())for(first in listOf(true,false))withMachine(record){container,network,_ ->
            val session=container.session;val rotary=record["block"].asText().endsWith(":rotary_condensentrator")
            fun deliver(sample: JsonNode){assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(sample)))}
            assertEquals(container.canControlConversion,rotary);assertFalse(container.cycleConversion());assertNull(network.take())
            deliver(record["initial"]);assertEquals(record["properties"].size(),if(rotary)18 else 19)
            deliver(record["seeded"]);val seeded=container.machineState.snapshot;assertEquals(seeded.energy?.value,12345678L.toBigInteger());assertEquals(seeded.chemicals.map {it.amount},if(rotary)listOf(111L) else listOf(111L,222L));assertEquals(seeded.tanks.single().amount,if(rotary)222L else 333L)
            if(rotary) {
                assertNull(seeded.progress);assertEquals(seeded.energyConsumptionPerTick,70000L.toBigInteger())
                for(mode in record["modes"]) {
                    deliver(mode["packet"]);val accepted=container.machineState.snapshot
                    assertEquals(accepted.conversionDirection?.name,if(mode["fluidToGas"].asBoolean())"FLUID_TO_CHEMICAL" else "CHEMICAL_TO_FLUID")
                    assertTrue(container.cycleConversion());val sent=network.take() as ChannelC2SP;assertEquals(sent.channel.toString(),"mekanism:gui_interact");assertEquals(sent.data,packet(record["conversionCommand"]));assertSame(container.machineState.snapshot,accepted)
                }
            } else {
                assertNull(seeded.conversionDirection);assertFalse(container.cycleConversion());assertEquals(seeded.progress?.value,17L.toBigInteger());assertEquals(seeded.progress?.capacity,100L.toBigInteger());assertEquals(seeded.chemicals[1].chemical.toString(),"mekanism:ethene")
                deliver(record["variableRecipeState"]);val changed=container.machineState.snapshot;assertEquals(changed.progress?.capacity,60L.toBigInteger());assertEquals(changed.properties["energy_per_tick"],1234567L);assertNull(changed.energyConsumptionPerTick)
            }
            val accepted=container.machineState.snapshot
            val bad=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(if(rotary)0 else 4);writeShort(if(rotary)16 else 18);if(rotary)writeByte(2) else writeVarInt(-1)}.toArray()
            expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),bad)};assertSame(container.machineState.snapshot,accepted)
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
    @Test fun `original dual direction ports preserve purpose independently of bidirectional permission`() {
        val roles=mapOf("NONE" to MachinePortRole.GENERAL,"INPUT" to MachinePortRole.INPUT,"OUTPUT" to MachinePortRole.OUTPUT,"INPUT_OUTPUT" to MachinePortRole.COMBINED,"ENERGY" to MachinePortRole.POWER_ITEM)
        var states=0;var commands=0
        for(record in records())withMachine(record){container,network,entity ->
            val session=container.session;assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
            val control=requireNotNull(container.portControl)
            val families=listOf("item" to record["itemPorts"])+record["materialPorts"].properties().map {it.key to it.value}
            assertEquals(control.configurations(container).size,4)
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
                val key=when(family){"item"->"config6";"gas"->"config2";else->"config1"}
                expectThrows(IllegalArgumentException::class.java){entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6),key to intArrayOf(42))))};assertSame(entity.portConfigurations(),accepted)
            }
        }
        assertEquals(states,24);assertEquals(commands,108)
    }
    @Test fun `conversion direction uses generic retained controls and all native slot hit targets remain accessible`() {
        for(record in records())withMachine(record){container,network,_ ->
            assertTrue(ClientPayloadChannels.dispatch(container.session,ResourceLocation.of("mekanism:update_container"),packet(record["initial"])))
            val gui=de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482.01f,279.51f));gui::session.forceSet(container.session);gui.context::session.forceSet(container.session);gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue());gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply {load()});gui.resolutionUpdate=false
            val screen=de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineContainerScreen(gui,container);val mesh=de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement(screen)
            try {
                screen.tick();mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work();val layout=container.layout
                val center=(screen.size-de.bixilon.kmath.vec.vec2.f.Vec2f(layout.panelWidth.toFloat(),layout.panelHeight.toFloat()))/2f;val origin=de.bixilon.kmath.vec.vec2.f.Vec2f(maxOf(center.x,152f),center.y)
                for(slot in layout.visibleSlots){val hit=requireNotNull(screen.getAt(origin+de.bixilon.kmath.vec.vec2.f.Vec2f(slot.x+8f,slot.y+8f)));val items=hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement;assertEquals(requireNotNull(items.getAt(hit.second)).first.slotId,slot.id)}
                if(container.canControlConversion) {
                    val direction=container.machineState.snapshot.conversionDirection
                    val hit=requireNotNull(screen.getAt(origin+de.bixilon.kmath.vec.vec2.f.Vec2f(-147f,165f)));val button=hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement;assertFalse(button.disabled)
                    while(network.take()!=null){}
                    button.onMouseAction(hit.second,de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons.LEFT,de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions.PRESS,1)
                    val sent=network.take() as ChannelC2SP;assertEquals(sent.data,packet(record["conversionCommand"]));assertEquals(container.machineState.snapshot.conversionDirection,direction)
                }
                val size=screen.cache.data.size;mesh.prepareAsync();assertEquals(screen.cache.data.size,size);assertTrue(size>1000)
            }finally{mesh.unload()}
        }
    }
}
