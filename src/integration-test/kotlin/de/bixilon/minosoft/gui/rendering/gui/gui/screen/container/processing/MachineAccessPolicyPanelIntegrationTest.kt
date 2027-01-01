/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement
import de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement
import de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputElement
import org.testng.Assert.*
import org.testng.annotations.Test

class MachineAccessPolicyPanelIntegrationTest {
    @Test fun `server forced close retires the opened container without an echo packet`() {
        IT.VERSION
        val session=createSession(version="1.20.4");val network=session.connection as de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork;network.active=true
        val layout=MachineLayout(1,listOf(MachineSlot(0,50,31)));val type=MachineContainer.type(ResourceLocation.of("test:forced_close"),layout)
        val container=MachineContainer(session,type,TextComponent("Remote"),1,layout)
        session.player.items.containers[1]=container;session.player.items.opened=container
        de.bixilon.minosoft.protocol.packets.s2c.play.container.CloseContainerS2CP(de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer(byteArrayOf(1),session)).handle(session)
        assertNull(session.player.items.opened);assertNull(session.player.items.containers[1]);assertNull(network.take())
    }
    @Test fun `delayed remote screen open cannot replace a newer authoritative container`() {
        IT.VERSION
        val session=createSession(version="1.20.4");val network=session.connection as de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork;network.active=true
        val gui=GuiRenderTestUtil.create(Vec2f(482f,279.5f));gui::session.forceSet(session);gui.context::session.forceSet(session);gui.context::queue.forceSet(Queue());gui::atlas.forceSet(AtlasManager(gui.context).apply {load()})
        val layout=MachineLayout(1,listOf(MachineSlot(0,50,31)));val type=MachineContainer.type(ResourceLocation.of("test:remote"),layout)
        val old=MachineContainer(session,type,TextComponent("Old"),1,layout);val current=MachineContainer(session,type,TextComponent("Current"),2,layout)
        session.player.items.containers[1]=old;session.player.items.containers[2]=current;session.player.items.opened=current
        val oldScreen=MachineContainerScreen(gui,old);oldScreen.onOpen();assertSame(session.player.items.opened,current)
        oldScreen.onClose();assertSame(session.player.items.opened,current);assertNull(network.take())
        val currentScreen=MachineContainerScreen(gui,current);currentScreen.onOpen();assertSame(session.player.items.opened,current);currentScreen.onClose()
        assertTrue(network.take() is de.bixilon.minosoft.protocol.packets.c2s.play.container.CloseContainerC2SP);assertNull(network.take())
        val local=MachineContainer(session,type,TextComponent("Local"),0,layout);val localScreen=MachineContainerScreen(gui,local);localScreen.onOpen();assertSame(session.player.items.opened,local);localScreen.onClose()
    }
    @Test fun `paged policy rows stay addressable while input and acknowledged state remain independent`() {
        IT.VERSION
        val session=createSession(version="1.20.4");val gui=GuiRenderTestUtil.create(Vec2f(482f,279.5f))
        gui::session.forceSet(session);gui.context::session.forceSet(session);gui.context::queue.forceSet(Queue());gui::atlas.forceSet(AtlasManager(gui.context).apply {load()});gui.resolutionUpdate=false
        val requests=mutableListOf<Any>()
        val control=object:MachineAccessPolicyControl {
            override val maximumNameLength=16
            override fun acceptsName(name: String)=name.length in 1..16 && name.all {it.isLetterOrDigit()}
            override fun selectMode(container: MachineContainer,mode: MachineAccessMode):Boolean {requests+=mode;return true}
            override fun toggleOverride(container: MachineContainer):Boolean {requests+="override";return true}
            override fun addTrusted(container: MachineContainer,name:String):Boolean {requests+=name;return true}
            override fun removeTrusted(container: MachineContainer,index:Int,expectedName:String):Boolean {requests+=index to expectedName;return true}
        }
        val layout=MachineLayout(2,listOf(MachineSlot(0,146,18),MachineSlot(1,146,97)),panelHeight=238,inventoryY=154)
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:policy"),layout),TextComponent("Policy"),1,layout,accessPolicyControl=control)
        val panel=MachineAccessPolicyPanel(gui,container);val mesh=GUIMeshElement(panel)
        fun button(x:Float,y:Float)=requireNotNull(panel.getAt(Vec2f(x,y))).first as ButtonElement
        try {
            panel.update();assertTrue(button(2f,2f).disabled)
            container.machineState.update(MachineScreenSnapshot(1,access=MachineAccessState(session.player.uuid,"Owner",MachineAccessMode.PUBLIC,false,List(9){"Visitor$it"})))
            panel.update();mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work()
            button(2f,2f).submit();assertEquals(requests.last(),MachineAccessMode.PRIVATE);assertEquals(container.machineState.snapshot.access?.mode,MachineAccessMode.PUBLIC)
            button(2f,24f).submit();assertEquals(requests.last(),"override")
            val input=requireNotNull(panel.getAt(Vec2f(2f,46f))).first as TextInputElement
            input.value="AccessVisitor";assertFalse(button(78f,46f).disabled);button(78f,46f).submit();assertEquals(requests.last(),"AccessVisitor");assertEquals(input.value,"")
            button(86f,106f).submit();button(78f,64f).submit();assertEquals(requests.last(),2 to "Visitor2")
            repeat(3){button(86f,106f).submit()};assertTrue(button(86f,106f).disabled);button(78f,64f).submit();assertEquals(requests.last(),8 to "Visitor8")
            container.machineState.update(MachineScreenSnapshot(2,access=MachineAccessState(session.player.uuid,"Owner",MachineAccessMode.TRUSTED,true,listOf("Only"))))
            panel.update();assertTrue(button(2f,106f).disabled);assertTrue(button(86f,106f).disabled);button(78f,64f).submit();assertEquals(requests.last(),0 to "Only")
            container.machineState.update(MachineScreenSnapshot(3,access=MachineAccessState(java.util.UUID.randomUUID(),"Other",MachineAccessMode.PUBLIC,false,listOf("Only"))))
            panel.update();assertTrue(button(2f,2f).disabled);assertTrue(button(78f,64f).disabled);assertFalse(input.editable)
            mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work();assertTrue(panel.cache.data.size>1000)
        }finally {mesh.unload()}
    }
}
