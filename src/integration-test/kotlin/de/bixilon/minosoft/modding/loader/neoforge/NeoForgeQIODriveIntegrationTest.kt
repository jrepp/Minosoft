/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.accounts.types.offline.OfflineAccount
import de.bixilon.minosoft.data.container.machine.*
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

class NeoForgeQIODriveIntegrationTest {
    @Test fun `original drive menu slots frequency lists and twelve exact commands reach owned native controls`() {
        val root=Path.of(System.getenv("MINOSOFT_QIO_DRIVE_FIXTURES") ?: throw SkipException("Set original drive fixtures"))
        val record=ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["qioDriveMenu"]
        assertEquals(record["properties"].size(),6);assertEquals(record["slots"].size(),48)
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set source pack")))
        IT.VERSION;val session=createSession(worldSize=1,version="1.20.4");val network=session.connection as TestNetwork;network.active=true
        val owner=OfflineAccount("FactoryFixture",null);owner::uuid.forceSet(java.util.UUID.fromString(record["owner"].asText()));session::account.forceSet(owner)
        val outsider=OfflineAccount("Outsider",null);val position=BlockPosition(0,0,0);val block=NeoForgeMachineAdapter.QIO_DRIVE_ARRAY
        fun packet(receipt: JsonNode): ByteArray {val path=root.resolve(receipt["file"].asText());require(Files.size(path)<=65536);val bytes=Files.readAllBytes(path);assertEquals(bytes.size,receipt["bytes"].asInt());assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes}
        fun deliver(receipt: JsonNode){assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(receipt)))}
        SessionContentBridge.register("test:qio-drive-content",target.content){it===session}.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST));session.world[position]=requireNotNull(session.registries.block[block]).states.default
            val opening=OutByteBuffer().apply {writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(block.toString()));writeByte(8);writeShort(5);writeBareByteArray("Drive".encodeToByteArray());writeVarInt(8);writeLong(0L)}.toArray()
            val adapter=NeoForgeMachineAdapter(target.catalog);lateinit var container:MachineContainer
            adapter.register("test:qio-drive-menu").use {
                assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container=session.player.items.opened as MachineContainer
                assertTrue((session.world[position]!!.block as de.bixilon.minosoft.modding.runtime.content.ContentBlock).definition.consumesInteraction);assertEquals(container.layout.machineSlots,12);assertEquals(container.layout.visibleSlots.map {listOf(it.id,it.x,it.y)},record["slots"].take(12).map {listOf(it["index"].asInt(),it["x"].asInt(),it["y"].asInt())})
                val control=requireNotNull(container.frequencyControl);assertFalse(container.canControlRedstone);assertNull(container.portControl);assertNull(container.upgradeControl)
                assertFalse(control.setName(container,"CF_QIO_0",MachineAccessMode.PUBLIC))
                val wrongList=packet(record["frequencies"][0]["list"]).copyOf().also {it[4]=3}
                expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),wrongList)}
                assertEquals(container.machineState.snapshot.revision,0L)
                deliver(record["initial"]);assertNull(container.machineState.snapshot.energy);assertNull(container.machineState.snapshot.progress);assertNull(requireNotNull(container.machineState.snapshot.frequency).selected)
                var requests=0
                fun sent(receipt: JsonNode,channel: ResourceLocation){val value=network.take() as ChannelC2SP;assertEquals(value.channel,channel);assertEquals(value.data,packet(receipt));requests++}
                for(row in record["frequencies"]){deliver(row["list"])}
                for((index,row) in record["frequencies"].withIndex()) {
                    val mode=MachineAccessMode.entries[index];val expected=MachineFrequencyIdentity(row["name"].asText(),mode,owner.uuid)
                    val state=container.machineState.snapshot
                    assertTrue(control.select(container,expected));sent(record["commands"].single {it["mode"].asInt()==index && it.has("set") && it["set"].asBoolean()}["packet"],ResourceLocation.of("mekanism:set_tile_frequency"))
                    assertSame(container.machineState.snapshot,state);deliver(row["selected"])
                    val selected=requireNotNull(container.machineState.snapshot.frequency?.selected);assertEquals(selected.identity,expected);assertEquals(selected.color,MekanismPrimaryColors.defaults[row["color"].asInt()]);assertEquals(selected.items.capacity.toLong(),16000L);assertEquals(selected.types.capacity.toInt(),128)
                    assertFalse(control.select(container,expected));assertNull(network.take())
                    for(reverse in listOf(false,true)) {assertTrue(control.cycleColor(container,reverse));sent(record["commands"].single {it["mode"].asInt()==index && it.has("next") && it["next"].asBoolean()==!reverse}["packet"],ResourceLocation.of("mekanism:set_frequency_color"))}
                    assertTrue(control.remove(container,expected));sent(record["commands"].single {it["mode"].asInt()==index && it.has("set") && !it["set"].asBoolean()}["packet"],ResourceLocation.of("mekanism:set_tile_frequency"))
                    session::account.forceSet(outsider);assertFalse(control.remove(container,expected));assertFalse(control.cycleColor(container));assertNull(network.take());session::account.forceSet(owner)
                }
                assertEquals(requests,12);deliver(record["cleared"]);assertNull(requireNotNull(container.machineState.snapshot.frequency).selected);assertFalse(control.cycleColor(container));assertNull(network.take())
                for(name in listOf("","a".repeat(17),"a\n","a\\b"))assertFalse(control.setName(container,name,MachineAccessMode.PUBLIC))
                assertTrue(control.acceptsName("Witch's Hut #7"));assertNull(network.take())
                val accepted=container.machineState.snapshot
                for(raw in listOf(byteArrayOf(1,1,7,1,0,1,0),packet(record["frequencies"][0]["selected"])+byteArrayOf(0))) {
                    expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),raw)};assertSame(container.machineState.snapshot,accepted)
                }
                session.world[position]=requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default;assertFalse(control.setName(container,"Other",MachineAccessMode.PUBLIC));assertNull(network.take())
            }
            assertFalse(requireNotNull(container.frequencyControl).setName(container,"Retired",MachineAccessMode.PUBLIC));assertNull(session.player.items.opened)
        }
    }
    @Test fun `native frequency editor paginates advertised groups and confirms deletion without optimistic state`() {
        IT.VERSION;val session=createSession(version="1.20.4")
        val gui=de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482f,279.5f))
        gui::session.forceSet(session);gui.context::session.forceSet(session);gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue());gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply {load()});gui.resolutionUpdate=false
        val requests=mutableListOf<Any>()
        val control=object:MachineFrequencyControl {
            override val maximumNameLength=16
            override fun acceptsName(name: String)=name.length in 1..16
            override fun setName(container: MachineContainer,name: String,mode: MachineAccessMode):Boolean {requests+=name to mode;return true}
            override fun select(container: MachineContainer,identity: MachineFrequencyIdentity):Boolean {requests+=identity;return true}
            override fun remove(container: MachineContainer,identity: MachineFrequencyIdentity):Boolean {requests+="remove" to identity;return true}
            override fun cycleColor(container: MachineContainer,reverse: Boolean):Boolean {requests+=reverse;return true}
        }
        val layout=MachineLayout(12,List(12){MachineSlot(it,34+it%6*18,70+it/6*18)},panelHeight=214,inventoryY=130)
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:named_storage"),layout),null,1,layout,frequencyControl=control)
        val panel=de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineFrequencyPanel(gui,container)
        fun button(x: Float,y: Float)=requireNotNull(panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(x,y))).first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
        assertTrue(button(110f,25f).disabled)
        fun frequency(name: String,mode: MachineAccessMode)=MachineFrequency(MachineFrequencyIdentity(name,mode,session.player.uuid),"Owner name for complete hover details",0x123456,MachineGaugeState(0,16000),MachineGaugeState(0,128))
        val public=List(5){frequency("Public$it",MachineAccessMode.PUBLIC)};val private=frequency("Private",MachineAccessMode.PRIVATE)
        val state=MachineScreenSnapshot(1,frequency=MachineFrequencyState(public[0],public,listOf(private),emptyList()));container.machineState.update(state);assertTrue(panel.update())
        assertTrue(button(10f,45f).disabled);button(10f,67f).submit();assertEquals(requests.last(),public[1].identity);assertSame(container.machineState.snapshot,state)
        button(110f,90f).submit();assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button(10f,45f).text).message,"Public2");button(110f,90f).submit();assertTrue(button(110f,90f).disabled);assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button(10f,45f).text).message,"Public4")
        val input=panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(20f,26f))!!.first as de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement;input.value="New group";assertFalse(button(110f,25f).disabled);button(110f,25f).submit();assertEquals(requests.last(),"New group" to MachineAccessMode.PUBLIC);assertEquals(input.value,"")
        val count=requests.size;button(10f,112f).submit();assertEquals(requests.size,count);assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button(10f,112f).text).message,"Confirm delete");button(10f,112f).submit();assertEquals(requests.last(),"remove" to public[0].identity);assertSame(container.machineState.snapshot,state)
        button(10f,5f).submit();assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button(10f,45f).text).message,"Private");button(10f,45f).submit();assertEquals(requests.last(),private.identity)
        val visitor=public[0].copy(identity=public[0].identity.copy(owner=java.util.UUID.randomUUID()))
        container.machineState.update(state.copy(revision=2,frequency=MachineFrequencyState(visitor,public,listOf(private),emptyList())));assertTrue(panel.update());assertTrue(button(10f,112f).disabled);assertTrue(button(10f,135f).disabled)
        panel.onClose()
    }
    @Test fun `native resource group lists copy their inputs and validate membership and quantities`() {
        val id=MachineFrequencyIdentity("A",MachineAccessMode.PUBLIC,null)
        val frequency=MachineFrequency(id,"",0,MachineGaugeState(0,16000),MachineGaugeState(0,128))
        val input=mutableListOf(frequency);val state=MachineFrequencyState(frequency,input,emptyList(),emptyList());input.clear();assertEquals(state.options(MachineAccessMode.PUBLIC),listOf(frequency))
        expectThrows(IllegalArgumentException::class.java){MachineFrequencyState(null,emptyList(),listOf(frequency),emptyList())}
        expectThrows(IllegalArgumentException::class.java){MachineFrequencyState(null,listOf(frequency,frequency),emptyList(),emptyList())}
        expectThrows(IllegalArgumentException::class.java){MachineFrequencyState(null,List(1025){frequency},emptyList(),emptyList())}
        expectThrows(IllegalArgumentException::class.java){MachineGaugeState(1,0)}
    }
}
