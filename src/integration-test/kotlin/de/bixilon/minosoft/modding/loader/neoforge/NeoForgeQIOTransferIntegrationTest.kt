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

class NeoForgeQIOTransferIntegrationTest {
    @Test fun `original importer exporter filters commands and speed extensions match native menus`() {
        val root=Path.of(System.getenv("MINOSOFT_QIO_TRANSFER_FIXTURES") ?: throw SkipException("Set original transfer fixtures"))
        val records=ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["qioTransferMenus"]
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set source pack")))
        IT.VERSION
        var requests=0
        for(record in records) {
            val session=createSession(worldSize=1,version="1.20.4");val network=session.connection as TestNetwork;network.active=true
            val block=ResourceLocation.of(record["block"].asText());val position=BlockPosition(0,0,0)
            fun packet(receipt:JsonNode):ByteArray {
                val path=root.resolve(receipt["file"].asText());require(path.parent==root && Files.size(path)<=1048576)
                val bytes=Files.readAllBytes(path);assertEquals(bytes.size,receipt["bytes"].asInt());assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText());return bytes
            }
            fun deliver(receipt:JsonNode){assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),packet(receipt)))}
            fun sent(receipt:JsonNode,channel:String="gui_interact") {val value=network.take() as ChannelC2SP;assertEquals(value.channel,ResourceLocation.of("mekanism:$channel"));assertEquals(value.data,packet(receipt));requests++}
            SessionContentBridge.register("test:qio-transfer-content",target.content){it===session}.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session));session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST));session.world[position]=requireNotNull(session.registries.block[block]).states.default
                val opening=OutByteBuffer().apply {writeVarInt(1);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(block.toString()));writeByte(8);writeShort(8);writeBareByteArray("Transfer".encodeToByteArray());writeVarInt(8);writeLong(0L)}.toArray()
                val adapter=NeoForgeMachineAdapter(target.catalog);lateinit var container:MachineContainer
                adapter.register("test:qio-transfer-menu").use {
                    assertTrue(ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening));container=session.player.items.opened as MachineContainer
                    assertEquals(record["slots"].size(),38);assertEquals(container.layout.machineSlots,2);assertTrue(container.layout.visibleSlots.isEmpty());assertEquals(record["slots"][2]["class"].asText(),"MainInventorySlot")
                    assertNotNull(container.frequencyControl);assertNotNull(container.upgradeControl);assertNull(container.portControl);assertTrue(container.canControlRedstone)
                    val control=requireNotNull(container.itemRoutingControl);for(value in listOf("", "a".repeat(129),"minecraft:bad value","minecraft:bad\n"))assertFalse(control.acceptsPattern(MachineItemRule.Pattern.Kind.TAG,value));assertFalse(control.toggleUnfiltered(container));assertNull(network.take())
                    deliver(record["initial"]);val initial=container.machineState.snapshot
                    assertNull(initial.energy);assertNull(initial.progress);assertTrue(initial.itemRouting!!.filters.isEmpty());assertEquals(initial.itemRouting!!.allowUnfiltered,block==NeoForgeMachineAdapter.QIO_IMPORTER)
                    assertEquals(initial.itemRouting!!.roundRobin,if(block==NeoForgeMachineAdapter.QIO_EXPORTER)false else null)
                    deliver(record["filtered"]);val accepted=container.machineState.snapshot;val filters=accepted.itemRouting!!.filters
                    assertEquals(filters.size,3);assertTrue(filters.all {it.enabled});val item=filters[0].rule as MachineItemRule.Item;assertEquals(item.item,ResourceLocation.of("minecraft:stone"));assertFalse(item.fuzzy)
                    assertEquals((filters[1].rule as MachineItemRule.Pattern).value,"minecraft:log*");assertEquals((filters[2].rule as MachineItemRule.Pattern).value,"mine*")
                    val itemReader=de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer(packet(record["filterRequests"][0]["add"]),session)
                    itemReader.readBlockPosition();itemReader.readVarInt();itemReader.readBoolean();itemReader.readBoolean()
                    val carried=requireNotNull(itemReader.readItemStack())
                    assertEquals(control.fromStack(container,carried,false),item,"Normal cursor decoding must retain exact source metadata")
                    val countOnly=carried.with(count=23)!!
                    assertEquals(control.fromStack(container,countOnly,false),item)
                    val renamed=carried.copy(display=de.bixilon.minosoft.data.container.stack.properties.DisplayProperty.DEFAULT)
                    assertFalse(control.fromStack(container,renamed,false).data.snapshot().containsKey("display"))
                    val metadata=item.data.snapshot();assertTrue(metadata.containsKey("display"));(metadata as MutableMap).clear();assertTrue(item.data.snapshot().containsKey("display"))
                    for((index,filter)in filters.withIndex()) {
                        val receipt=record["filterRequests"][index]
                        assertFalse(control.add(container,filter));assertNull(network.take())
                        deliver(record["initial"]);assertTrue(control.add(container,filter));sent(receipt["add"],"new_filter");assertTrue(container.machineState.snapshot.itemRouting!!.filters.isEmpty())
                        deliver(record["filtered"]);assertTrue(control.edit(container,index,filter,null));sent(receipt["remove"],"edit_filter")
                        assertTrue(control.edit(container,index,filter,filter.copy(enabled=false)));sent(receipt["disable"],"edit_filter")
                        assertFalse(control.edit(container,index,filter.copy(enabled=false),null));assertNull(network.take())
                        if(index==0){assertTrue(control.edit(container,index,filter,filter.copy(rule=item.copy(fuzzy=true))));sent(receipt["fuzzy"],"edit_filter")}
                        for((direction,name)in listOf(MachineItemRoutingControl.Move.UP to "MOVE_FILTER_UP",MachineItemRoutingControl.Move.DOWN to "MOVE_FILTER_DOWN",MachineItemRoutingControl.Move.FIRST to "MOVE_FILTER_TO_TOP",MachineItemRoutingControl.Move.LAST to "MOVE_FILTER_TO_BOTTOM")) {
                            val valid=if(direction in listOf(MachineItemRoutingControl.Move.UP,MachineItemRoutingControl.Move.FIRST))index>0 else index<2
                            assertEquals(control.move(container,index,filter,direction),valid)
                            if(valid)sent(record["commands"][name][index]) else assertNull(network.take())
                        }
                    }
                    assertTrue(control.toggleUnfiltered(container));sent(record["commands"][if(block==NeoForgeMachineAdapter.QIO_IMPORTER)"QIO_TOGGLE_IMPORT_WITHOUT_FILTER" else "QIO_TOGGLE_EXPORT_WITHOUT_FILTER"][0])
                    assertEquals(control.toggleRoundRobin(container),block==NeoForgeMachineAdapter.QIO_EXPORTER)
                    if(block==NeoForgeMachineAdapter.QIO_EXPORTER)sent(record["commands"]["ROUND_ROBIN_BUTTON"][0]) else assertNull(network.take())
                    assertTrue(container.cycleRedstone());sent(record["commands"]["NEXT_REDSTONE_CONTROL"][0]);assertTrue(container.cycleRedstone(reverse=true));sent(record["commands"]["PREVIOUS_REDSTONE_CONTROL"][0])
                    deliver(record["toggled"]);assertEquals(container.machineState.snapshot.itemRouting!!.allowUnfiltered,!initial.itemRouting!!.allowUnfiltered)
                    val stable=container.machineState.snapshot
                    for(raw in listOf(packet(record["filtered"])+byteArrayOf(0),byteArrayOf(1,1,7,7,7,1,99))) {
                        expectThrows(IllegalArgumentException::class.java){ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),raw)};assertSame(container.machineState.snapshot,stable)
                    }
                    assertTrue(requireNotNull(container.upgradeControl).open(container));assertNotNull(network.take());assertNotNull(network.take());deliver(record["upgrades"]["combined"])
                    assertEquals(container.machineState.snapshot.upgrades!!.entries.map {it.id.path},listOf("speed"))
                    assertTrue(container.machineState.snapshot.upgrades!!.entries.single().installed>0)
                    session.world[position]=requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default;assertFalse(control.toggleUnfiltered(container));assertNull(network.take())
                }
                assertFalse(container.itemRoutingControl!!.toggleUnfiltered(container));assertNull(session.player.items.opened)
            }
        }
        assertEquals(requests,43)
    }

    @Test fun `native filter editor preserves ghost cursor and acknowledged rules across edits and pages`() {
        IT.VERSION;val session=createSession(version="1.20.4")
        val gui=de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil.create(de.bixilon.kmath.vec.vec2.f.Vec2f(482f,279.5f))
        gui::session.forceSet(session);gui.context::session.forceSet(session);gui.context::queue.forceSet(de.bixilon.kutil.concurrent.queue.Queue());gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply {load()});gui.resolutionUpdate=false
        val requests=mutableListOf<Any>()
        val control=object:MachineItemRoutingControl {
            override fun acceptsPattern(kind:MachineItemRule.Pattern.Kind,value:String)=value in listOf("minecraft:log*","mine*")
            override fun fromStack(container:MachineContainer,stack:de.bixilon.minosoft.data.container.stack.ItemStack,fuzzy:Boolean)=MachineItemRule.Item(stack.item.identifier,de.bixilon.minosoft.data.nbt.ImmutableNbtCompound(stack.toNbt(session.version,session.registries)),fuzzy)
            override fun add(container:MachineContainer,filter:MachineItemFilter):Boolean {requests+=filter;return true}
            override fun edit(container:MachineContainer,index:Int,expected:MachineItemFilter,replacement:MachineItemFilter?):Boolean {requests+=Triple(index,expected,replacement);return true}
            override fun move(container:MachineContainer,index:Int,expected:MachineItemFilter,direction:MachineItemRoutingControl.Move):Boolean {requests+=Triple(index,expected,direction);return true}
            override fun toggleUnfiltered(container:MachineContainer)=true
            override fun toggleRoundRobin(container:MachineContainer)=true
        }
        val layout=MachineLayout(2,emptyList(),panelHeight=248,inventoryY=174)
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:item_router"),layout),null,1,layout,itemRoutingControl=control)
        val panel=de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing.MachineItemRoutingPanel(gui,container)
        fun button(x:Float,y:Float)=panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(x,y))!!.first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
        assertTrue(button(60f,25f).disabled)
        val state=MachineScreenSnapshot(1,itemRouting=MachineItemRoutingState(emptyList(),false))
        container.machineState.update(state);assertTrue(panel.update());assertTrue(button(60f,25f).disabled)
        val stone=de.bixilon.minosoft.data.container.stack.ItemStack(requireNotNull(session.registries.item[ResourceLocation.of("minecraft:stone")]),count=17,nbt=de.bixilon.minosoft.data.container.stack.properties.NbtProperty(mapOf("test" to intArrayOf(1,2,3))))
        container.floating=stone;panel.update();assertFalse(button(60f,25f).disabled)
        val ghost=de.bixilon.minosoft.gui.rendering.gui.gui.dragged.elements.item.FloatingItem(gui,stone,container)
        val add=button(60f,25f)
        for(action in listOf(de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions.PRESS,de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions.RELEASE)) {
            val target=add.onDragMouseAction(de.bixilon.kmath.vec.vec2.f.Vec2f(4f),de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons.LEFT,action,1,ghost)
            ghost.onDragMouseAction(de.bixilon.kmath.vec.vec2.f.Vec2f(4f),de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons.LEFT,action,1,target)
        }
        assertEquals(requests.size,1);val first=requests.last() as MachineItemFilter
        assertSame(container.floating,stone);assertEquals(stone.count,17);assertEquals((first.rule as MachineItemRule.Item).data.snapshot()["test"] as IntArray,intArrayOf(1,2,3));assertSame(container.machineState.snapshot,state)
        button(10f,4f).submit()
        val input=panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(60f,4f))!!.first as de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
        input.value="INVALID TAG";assertTrue(button(60f,25f).disabled);input.value="minecraft:log*";assertFalse(button(60f,25f).disabled);button(60f,25f).submit();val tag=requests.last() as MachineItemFilter
        button(10f,4f).submit();input.value="mine*";button(60f,25f).submit();val namespace=requests.last() as MachineItemFilter
        container.machineState.update(state.copy(revision=2,itemRouting=MachineItemRoutingState(listOf(first,tag,namespace),false)));panel.update()
        button(32f,50f).submit();assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button(10f,25f).text).message,"Exact")
        container.floating=null;button(10f,25f).submit();button(60f,25f).submit()
        assertEquals(requests.last(),Triple(0,first,first.copy(rule=(first.rule as MachineItemRule.Item).copy(fuzzy=true))))
        button(130f,95f).submit();assertTrue(button(130f,95f).disabled);button(10f,50f).submit();assertEquals(requests.last(),Triple(2,namespace,namespace.copy(enabled=false)))
        panel.onClose()
        for(value in listOf("", "a".repeat(129),"minecraft:bad value","minecraft:bad\n"))assertFalse(control.acceptsPattern(MachineItemRule.Pattern.Kind.TAG,value))
        val filters=mutableListOf(first);val copied=MachineItemRoutingState(filters,false);filters.clear();assertEquals(copied.filters,listOf(first))
        expectThrows(IllegalArgumentException::class.java){MachineItemRoutingState(List(257){first},false)}
    }
}
