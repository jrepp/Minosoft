/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.data.container.machine.MachinePortKind
import de.bixilon.minosoft.data.container.machine.MachinePortRole
import de.bixilon.minosoft.data.container.machine.MachinePortControl
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.container.machine.MachinePortAction
import de.bixilon.minosoft.data.container.machine.MachineLayout
import de.bixilon.minosoft.data.container.machine.MachineSlot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

class MachinePortDomainPanelIntegrationTest {
    @Test fun `domain selector retains route purpose and submits only the selected native domain`() {
        IT.VERSION
        val gui = GuiRenderTestUtil.create();gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply { load() })
        val session = createSession(version = "1.20.4");gui::session.forceSet(session);gui.context::session.forceSet(session)
        val energy = MachinePortConfiguration(ResourceLocation.of("test:power"),List(6) { MachinePortMode.INPUT })
        val items = MachinePortConfiguration(ResourceLocation.of("test:items"),List(6) { MachinePortMode.BIDIRECTIONAL },MachinePortKind.ITEM,List(6) { MachinePortRole.PRIMARY_OUTPUT })
        var available = listOf(energy,items)
        val requests = mutableListOf<ResourceLocation>()
        var ejecting: Boolean? = null
        val ejectRequests = mutableListOf<ResourceLocation>()
        val control = object : MachinePortControl {
            override fun ejection(container: MachineContainer,domain: ResourceLocation): Boolean? = if(domain == items.domain) ejecting else null
            override fun toggleEjection(container: MachineContainer,domain: ResourceLocation): Boolean { ejectRequests += domain;return true }
            override fun snapshot(container: MachineContainer) = energy
            override fun configurations(container: MachineContainer) = available
            override fun configure(container: MachineContainer,side: MachinePortSide,action: MachinePortAction): Boolean = error("The panel must submit an explicit selected domain")
            override fun configure(container: MachineContainer,domain: ResourceLocation,side: MachinePortSide,action: MachinePortAction): Boolean { requests += domain;return true }
        }
        val layout = MachineLayout(1,listOf(MachineSlot(0,50,31)))
        val container = MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:ports"),layout),TextComponent("Ports"),1,layout,portControl = control)
        val panel = MachinePortPanel(gui,container);assertTrue(panel.poll())
        fun button(x: Float,y: Float) = requireNotNull(panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(x,y))).first as ButtonElement
        val next = button(1f,13f);next.submit();assertEquals(requests.last(),energy.domain)
        button(125f,2f).submit();assertEquals(ChatComponent.of(next.text).message,"front: output 1")
        next.submit();assertEquals(requests.last(),items.domain)
        available = listOf(energy,MachinePortConfiguration(items.domain,List(6) { MachinePortMode.INPUT },MachinePortKind.ITEM,List(6) { MachinePortRole.AUXILIARY }))
        assertTrue(panel.poll());assertEquals(ChatComponent.of(next.text).message,"front: auxiliary");next.submit();assertEquals(requests.last(),items.domain)
        assertNull(panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(1f,111f)))
        ejecting = false;assertTrue(panel.poll());assertEquals(panel.panelHeight,128f)
        val eject = button(1f,111f);assertEquals(ChatComponent.of(eject.text).message,"Auto output: off")
        eject.submit();assertEquals(ejectRequests,listOf(items.domain));assertFalse(panel.poll());assertEquals(ChatComponent.of(eject.text).message,"Auto output: off")
        ejecting = true;assertTrue(panel.poll());assertEquals(ChatComponent.of(eject.text).message,"Auto output: on")
        available = listOf(energy);assertTrue(panel.poll());assertEquals(panel.panelHeight,110f)
        assertNull(panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(1f,111f)))
assertNull(panel.getAt(de.bixilon.kmath.vec.vec2.f.Vec2f(125f,2f)))
        next.submit();assertEquals(requests.last(),energy.domain)
        val gas = MachinePortConfiguration(ResourceLocation.of("test:gas"),List(6) { MachinePortMode.INPUT },MachinePortKind.CHEMICAL)
        val slurry = MachinePortConfiguration(ResourceLocation.of("test:slurry"),List(6) { MachinePortMode.INPUT },MachinePortKind.CHEMICAL)
        available = listOf(gas,slurry);assertTrue(panel.poll())
        val heading = panel.javaClass.getDeclaredField("heading").apply { isAccessible = true }.get(panel) as de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
        assertEquals(ChatComponent.of(heading.text).message,"Gas ports")
        button(125f,2f).submit();assertEquals(ChatComponent.of(heading.text).message,"Slurry ports")
        next.submit();assertEquals(requests.last(),slurry.domain)
    }
}
