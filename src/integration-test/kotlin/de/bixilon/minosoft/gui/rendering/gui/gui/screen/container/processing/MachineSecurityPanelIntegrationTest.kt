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
import org.testng.Assert.*
import org.testng.annotations.Test

class MachineSecurityPanelIntegrationTest {
    @Test fun `storage access hit targets stay below native equipment slots`() {
        IT.VERSION
        val session=createSession(version="1.20.4");val gui=GuiRenderTestUtil.create(Vec2f(482f,279.5f))
        gui::session.forceSet(session);gui.context::session.forceSet(session);gui.context::queue.forceSet(Queue());gui::atlas.forceSet(AtlasManager(gui.context).apply {load()});gui.resolutionUpdate=false
        val layout=MachineLayout(2,listOf(MachineSlot(0,16,18),MachineSlot(1,16,50)),List(5) {MachineEquipmentSlot(38+it,if(it<4) 5+it else 45,180,41+it*18)})
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:storage"),layout),TextComponent("Storage"),1,layout,securityRequest={_,_ -> true})
        container.machineState.update(MachineScreenSnapshot(1,security=MachineSecurityState(session.player.uuid,"Owner",MachineAccessMode.PUBLIC)))
        val screen=MachineContainerScreen(gui,container);val mesh=GUIMeshElement(screen)
        try {
            screen.tick();mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work()
            val equipment = requireNotNull(screen.getAt(Vec2f(335f,95f))).first
            assertTrue(equipment is ContainerItemsElement)
            val next=requireNotNull(screen.getAt(Vec2f(335f,214f))).first
            val previous=requireNotNull(screen.getAt(Vec2f(335f,238f))).first
            assertTrue(next is ButtonElement);assertTrue(previous is ButtonElement);assertTrue(next !== previous)
        } finally {mesh.unload()}
    }
    @Test fun `access panel gates owner requests and retains server acknowledged state`() {
        IT.VERSION
        val session=createSession(version="1.20.4");val gui=GuiRenderTestUtil.create(Vec2f(482f,279.5f))
        gui::session.forceSet(session);gui.context::session.forceSet(session);gui.context::queue.forceSet(Queue());gui::atlas.forceSet(AtlasManager(gui.context).apply {load()});gui.resolutionUpdate=false
        val requests=mutableListOf<Boolean>();val layout=MachineLayout(1,listOf(MachineSlot(0,50,31)))
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:machine"),layout),TextComponent("Machine"),1,layout,securityRequest={_,reverse -> requests+=reverse;true})
        val panel=MachineSecurityPanel(gui,container);val mesh=GUIMeshElement(panel)
        fun button(y: Float)=requireNotNull(panel.getAt(Vec2f(2f,y))).first as ButtonElement
        try {
            panel.update();assertTrue(button(24f).disabled);assertTrue(button(48f).disabled)
            container.machineState.update(MachineScreenSnapshot(1,security=MachineSecurityState(session.player.uuid,"Owner",MachineAccessMode.PRIVATE)))
            panel.update();mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work();assertFalse(button(24f).disabled);assertEquals(button(24f).text,"Local: private")
            button(24f).submit();button(48f).submit();assertEquals(requests,listOf(false,true));assertEquals(container.machineState.snapshot.security?.mode,MachineAccessMode.PRIVATE)
            container.machineState.update(MachineScreenSnapshot(2,security=MachineSecurityState(java.util.UUID.randomUUID(),"Other",MachineAccessMode.PUBLIC)));panel.update();assertTrue(button(24f).disabled);assertTrue(button(48f).disabled)
        } finally {mesh.unload()}
    }
}
