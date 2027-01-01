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

class MachineUpgradePanelIntegrationTest {
    @Test fun `upgrade controls expose acknowledged slots and paginate without losing native mesh or typed targets`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val gui = GuiRenderTestUtil.create(Vec2f(482f, 279.5f))
        gui::session.forceSet(session); gui.context::session.forceSet(session); gui.context::queue.forceSet(Queue())
        gui::atlas.forceSet(AtlasManager(gui.context).apply { load() }); gui.resolutionUpdate = false
        var opened = false
        var removed: Pair<ResourceLocation, Boolean>? = null
        val control = object : MachineUpgradeControl {
            override val inputSlot = 0
            override val outputSlot = 1
            override fun open(container: MachineContainer): Boolean { opened = true; return true }
            override fun pending(container: MachineContainer) = opened && container.machineState.snapshot.upgrades == null
            override fun remove(container: MachineContainer, upgrade: ResourceLocation, all: Boolean): Boolean { removed = upgrade to all; return true }
        }
        val layout = MachineLayout(5, listOf(MachineSlot(2, 50, 31), MachineSlot(3, 116, 31, false), MachineSlot(4, 10, 51)))
        val container = MachineContainer(session, MachineContainer.type(ResourceLocation.of("test:machine"), layout), TextComponent("Machine"), 1, layout, upgradeControl = control)
        val panel = MachineUpgradePanel(gui, container)
        val mesh = GUIMeshElement(panel)
        try {
            panel.update(); mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
            val open = requireNotNull(panel.getAt(Vec2f(2f))).first as ButtonElement
            open.submit(); assertTrue(opened); assertTrue(open.disabled)
            mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
            val waitingGeometry = panel.cache.data.size
            assertNull(container.getSlotType(0)); assertNull(panel.getAt(Vec2f(10f, 30f)))
            val entries = List(7) { MachineUpgradeEntry(ResourceLocation.of("test:upgrade_$it"), it, 8) }
            container.machineState.update(MachineScreenSnapshot(1, upgrades = MachineUpgradesState(entries, MachineGaugeState(5, 20))))
            panel.update(); mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
            assertTrue(panel.cache.data.size > waitingGeometry * 2, "The acknowledged panel must replace retained waiting geometry")
            val input = requireNotNull(panel.getAt(Vec2f(10f, 30f))).first as ContainerItemsElement
            assertEquals(input.getAt(Vec2f(10f, 30f))?.first?.slotId, 0)
            assertEquals(input.getAt(Vec2f(90f, 30f))?.first?.slotId, 1)
            val gauge = requireNotNull(panel.getAt(Vec2f(42f, 34f))).first as GaugeElement
            assertEquals(gauge.value, 5L.toBigInteger()); assertEquals(gauge.maximum, 20L.toBigInteger())
            assertTrue((requireNotNull(panel.getAt(Vec2f(10f, 70f))).first as ButtonElement).disabled)
            (requireNotNull(panel.getAt(Vec2f(10f, 106f))).first as ButtonElement).submit()
            assertEquals(removed, entries[1].id to false)
            val next = requireNotNull(panel.getAt(Vec2f(76f, 216f))).first as ButtonElement
            next.submit()
            (requireNotNull(panel.getAt(Vec2f(76f, 70f))).first as ButtonElement).submit()
            assertEquals(removed, entries[4].id to true)
            mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
            val retained = mesh.mesh; mesh.prepareAsync(); assertTrue(mesh.mesh === retained)
            assertTrue(panel.cache.data.size > 1000)
        } finally { mesh.unload() }
    }
}
