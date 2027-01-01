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

class NeoForgeSolarActivationIntegrationTest {
    private val root: Path get() = Path.of(System.getenv("MINOSOFT_SOLAR_ACTIVATION_FIXTURES") ?: throw SkipException("Set original chemical processor fixtures"))
    private fun record() = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["solarActivation"]
    private fun packet(receipt: JsonNode): ByteArray {
        val bytes=Files.readAllBytes(root.resolve(receipt["file"].asText()));assertEquals(bytes.size,receipt["bytes"].asInt())
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes
    }
    private fun withMachine(record: JsonNode, run: (MachineContainer,TestNetwork,MekanismProcessorBlockEntity)->Unit) {
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact pack")))
        IT.VERSION;val session=createSession(worldSize=1,version="1.20.4");val network=session.connection as TestNetwork;network.active=true
        // Match production Session event parenting; test sessions otherwise isolate global world observers.
        session::events.forceSet(de.bixilon.minosoft.modding.event.master.EventMaster(GlobalEventMaster))
        val position=BlockPosition(0,0,0);val id=ResourceLocation.of(record["block"].asText())
        MekanismProcessorBlockEntity.register("test:solar-activation-state-hosts").use {
            SessionContentBridge.register("test:solar-activation-state-content",target.content){it===session}.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                val block=requireNotNull(session.registries.block[id]);session.world[position]=block.states.default
                val entity=requireNotNull(session.world.chunks[position.chunkPosition]).applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismProcessorBlockEntity
                val opening=OutByteBuffer().apply {writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(id.toString()));writeByte(8);writeShort(4);writeBareByteArray("Chem".encodeToByteArray());writeVarInt(8);writeLong(0L)}.toArray()
                MekanismTileUpdates.register("test:solar-activation-state-tiles").use {
                    assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,packet(record["itemPorts"]["initial"])))
                    NeoForgeMachineAdapter(target.catalog).register("test:solar-activation-state-menu").use {
                        assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));run(session.player.items.opened as MachineContainer,network,entity)
                    }
                }
            }
        }
    }
    private fun deliver(container: MachineContainer, sample: JsonNode) = assertTrue(ClientPayloadChannels.dispatch(container.session,ResourceLocation.of("mekanism:update_container"),packet(sample)))
    @Test fun `original solar activator has no electrical upgrade or fabricated progress state and keeps independent activity`() {
        withMachine(record()) { container,_,entity ->
            val r=record();assertEquals(r["properties"].size(),8);assertEquals(r["slots"].size(),38)
            assertEquals(r["electricalContainers"].asInt(),0);assertFalse(r["upgrades"]["supported"].asBoolean())
            assertNull(container.upgradeControl);assertEquals(container.layout.machineSlots,2)
            assertEquals(container.layout.visibleSlots.map {it.id},listOf(0,1));assertTrue(container.layout.visibleSlots.all {it.insertable})
            deliver(container,r["initial"]);deliver(container,r["seeded"])
            val state=container.machineState.snapshot
            assertNull(state.energy);assertNull(state.energyQuantityUnit);assertNull(state.progress);assertNull(state.upgrades)
            assertEquals(state.chemicals.map {it.amount},listOf(111L,222L))
            assertEquals(state.chemicals.map {it.chemical.toString()},listOf("mekanism:lithium","mekanismgenerators:tritium"))
            assertEquals(state.operating,false)
            val session=container.session;val position=requireNotNull(container.position);val chunk=requireNotNull(session.world.chunks[position.chunkPosition]);val inactive=requireNotNull(session.world[position])
            val active=inactive.block.states.first {it.properties.entries.any {p ->p.key.name=="active" && p.value.toString()=="true"}}
            session.world[position]=active
            assertSame(session.player.items.opened,container)
            assertSame(session.world[position],active,"World must expose the source active state before its event")
            assertTrue(requireNotNull(session.world[position]).properties.entries.any {it.key.name=="active" && it.value.toString()=="true"})
            de.bixilon.minosoft.data.world.chunk.update.block.SingleBlockUpdate(chunk,position,inactive,active).fire(session)
            assertEquals(container.machineState.snapshot.operating,true);assertEquals(container.machineState.snapshot.revision,state.revision+1)
            val running=container.machineState.snapshot
            de.bixilon.minosoft.data.world.chunk.update.block.SingleBlockUpdate(chunk,position,inactive,active).fire(session);assertSame(container.machineState.snapshot,running)
            session.world[position]=inactive
            de.bixilon.minosoft.data.world.chunk.update.block.SingleBlockUpdate(chunk,position,active,inactive).fire(session)
            assertEquals(container.machineState.snapshot.operating,false)
            val accepted=container.machineState.snapshot
            val bad=OutByteBuffer().apply {writeByte(1);writeVarInt(1);writeVarInt(5);writeShort(3);writeVarLong(10001)}.toArray()
            expectThrows(IllegalArgumentException::class.java) {ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),bad)}
            assertSame(container.machineState.snapshot,accepted)
            val ports=entity.portConfigurations();expectThrows(IllegalArgumentException::class.java) {entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6))))};assertSame(entity.portConfigurations(),ports)
        }
    }
    @Test fun `original gas and item routes preserve fixed top all exact source commands and ejection without electrical domain`() {
        lateinit var retired: MachineContainer
        withMachine(record()) {container,network,entity ->
            retired=container;val r=record();deliver(container,r["seeded"]);val control=requireNotNull(container.portControl)
            assertEquals(control.configurations(container).map {it.domain.toString()}.toSet(),setOf("minecraft:item","mekanism:gas"))
            assertTrue(control.open(container));deliver(container,r["ejection"]["afterUpgrades"]["combined"])
            var states=0;var sentCount=0;var blockedCount=0
            val roles=mapOf("NONE" to MachinePortRole.GENERAL,"INPUT" to MachinePortRole.INPUT,"OUTPUT" to MachinePortRole.OUTPUT,"INPUT_OUTPUT" to MachinePortRole.COMBINED)
            for((domain,original) in listOf(ResourceLocation.of("minecraft:item") to r["itemPorts"],ResourceLocation.of("mekanism:gas") to r["materialPorts"]["gas"])) {
                for(sample in original["states"]) {
                    assertTrue(ClientPayloadChannels.dispatch(container.session,MekanismTileUpdates.channel,packet(sample["packet"])))
                    val config=control.configurations(container).single {it.domain==domain}
                    val mode=when {sample["canInput"].asBoolean() && sample["canOutput"].asBoolean()->MachinePortMode.BIDIRECTIONAL;sample["canInput"].asBoolean()->MachinePortMode.INPUT;sample["canOutput"].asBoolean()->MachinePortMode.OUTPUT;else->MachinePortMode.DISABLED}
                    for(side in MachinePortSide.entries) {
                        assertEquals(config.modes[side.ordinal],if(side==MachinePortSide.TOP)MachinePortMode.DISABLED else mode)
                        assertEquals(config.roles[side.ordinal],if(side==MachinePortSide.TOP)MachinePortRole.GENERAL else roles.getValue(sample["name"].asText()))
                    }
                    assertEquals(config.configurableSides,MachinePortSide.entries.filter {it!=MachinePortSide.TOP}.toSet())
                    val copy=MekanismProcessorBlockEntity(container.session,requireNotNull(container.position),requireNotNull(container.session.world[requireNotNull(container.position)]));copy.updateNBT(entity.toNbt())
                    assertEquals(copy.portConfigurations().single {it.domain==domain}.configurableSides,config.configurableSides);states++
                }
                while(network.take()!=null){}
                for(command in original["commands"]) {
                    val side=MachinePortSide.valueOf(command["side"].asText());val action=when(command["action"].asText()){ "LEFT"->MachinePortAction.NEXT;"RIGHT"->MachinePortAction.PREVIOUS;else->MachinePortAction.DISABLE}
                    if(side==MachinePortSide.TOP){assertFalse(control.configure(container,domain,side,action));assertNull(network.take());blockedCount++}
                    else {assertTrue(control.configure(container,domain,side,action));assertEquals((network.take() as ChannelC2SP).data,packet(command["packet"]));sentCount++}
                }
            }
            assertEquals(states,8);assertEquals(sentCount,30);assertEquals(blockedCount,6)
            assertFalse(control.configure(container,de.bixilon.minosoft.modding.api.energy.EnergyUnits.ELECTRICAL,MachinePortSide.FRONT,MachinePortAction.NEXT))
            val accepted=container.machineState.snapshot
            for(row in r["ejection"]["afterUpgrades"]["domains"]) {
                assertTrue(row["canEject"].asBoolean());val domain=ResourceLocation.of(if(row["family"].asText()=="GAS")"mekanism:gas" else "minecraft:item")
                assertTrue(control.toggleEjection(container,domain));assertEquals((network.take() as ChannelC2SP).data,packet(row["command"]));assertSame(container.machineState.snapshot,accepted)
            }
            val ports=entity.portConfigurations();expectThrows(IllegalArgumentException::class.java) {entity.updateNBT(mapOf("componentConfig" to mapOf("config2" to intArrayOf(1,1,1,1,1,1))))};assertSame(entity.portConfigurations(),ports)
        }
        assertNull(retired.session.player.items.opened)
        assertFalse(requireNotNull(retired.portControl).configure(retired,ResourceLocation.of("mekanism:gas"),MachinePortSide.FRONT,MachinePortAction.NEXT))
    }
    @Test fun `common port configuration owns its immutable fixed side mask and rejects contradictory routes`() {
        val sides=MachinePortSide.entries.filter {it!=MachinePortSide.TOP}.toMutableSet()
        val config=de.bixilon.minosoft.data.container.machine.MachinePortConfiguration(ResourceLocation.of("test:gas"),List(6){MachinePortMode.DISABLED},configurableSides=sides)
        sides.clear();assertEquals(config.configurableSides.size,5)
        expectThrows(IllegalArgumentException::class.java) {de.bixilon.minosoft.data.container.machine.MachinePortConfiguration(ResourceLocation.of("test:gas"),List(6){MachinePortMode.INPUT},configurableSides=emptySet())}
    }
    @Test fun `native powerless screen hides energy and disables all fixed top controls`() {
        for (record in listOf(record())) withMachine(record) { container, _, _ ->
            deliver(container, record["seeded"])
            val gui = de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482.01f, 279.51f))
            gui::session.forceSet(container.session); gui.context::session.forceSet(container.session)
            gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue())
            gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply { load() }); gui.resolutionUpdate = false
            val screen = de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineContainerScreen(gui, container)
            val mesh = de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement(screen)
            try {
                screen.tick(); mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
                val ports=screen.javaClass.getDeclaredField("ports").apply {isAccessible=true}.get(screen) as de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachinePortPanel
                ports.poll()
                val rows=ports.javaClass.getDeclaredField("buttons").apply {isAccessible=true}.get(ports) as List<*>
                for(index in 12..14) {
                    val row=requireNotNull(rows[index]);val button=row.javaClass.getDeclaredField("element").apply {isAccessible=true}.get(row) as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
                    assertTrue(button.disabled)
                }
                assertNull(container.machineState.snapshot.energy)
                val layout = container.layout
                val center = (screen.size - de.bixilon.kmath.vec.vec2.f.Vec2f(layout.panelWidth.toFloat(), layout.panelHeight.toFloat())) / 2f
                val origin = de.bixilon.kmath.vec.vec2.f.Vec2f(maxOf(center.x, 152f), center.y)
                for (slot in layout.visibleSlots) {
                    val hit = requireNotNull(screen.getAt(origin + de.bixilon.kmath.vec.vec2.f.Vec2f(slot.x + 8f, slot.y + 8f)))
                    val items = hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement
                    assertEquals(requireNotNull(items.getAt(hit.second)).first.slotId, slot.id)
                }
                assertTrue(screen.cache.data.size > 1000)
            } finally { mesh.unload() }
        }
    }

}
