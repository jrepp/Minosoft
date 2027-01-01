/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineGaugeState
import de.bixilon.minosoft.data.container.machine.MachineLayout
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.container.machine.MachineSlot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui", "modding"])
class MachineContainerScreenIntegrationTest {
    private fun renderer(size: Vec2f = Vec2f(1920f, 1080f)) = GuiRenderTestUtil.create(size).also { gui ->
        gui::atlas.forceSet(de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasManager(gui.context).apply { load() })
    }

    fun `idle mesh preparation preserves the retained element cache`() {
        val gui = renderer(Vec2f(482.0f, 279.5f))
        gui.resolutionUpdate = false
        val panel = de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement(gui, Vec2f(176.0f, 174.0f))
        val mesh = GUIMeshElement(panel)
        try {
            mesh.prepareAsync()
            val expected = panel.cache.data.size
            assertTrue(expected > 0)
            mesh.prepareAsync()
            assertEquals(panel.cache.data.size, expected, "An unchanged prepare must retain cached geometry")
        } finally { mesh.unload() }
    }

    fun `closing a GUI releases its last uploaded mesh and reopening rebuilds cached geometry`() {
        val gui=renderer()
        gui.context::queue.forceSet(Queue())
        gui::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
        gui.resolutionUpdate=false
        val panel=de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement(gui,Vec2f(40f))
        val wrapper=GUIMeshElement(panel)
        wrapper.onOpen(); wrapper.prepareAsync(); wrapper.postPrepare()
        val first=requireNotNull(wrapper.mesh)
        wrapper.onClose()
        assertTrue(wrapper.mesh==null)
        gui.context.queue.work()
        assertEquals(first.state,de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.UNLOADED)
        wrapper.onOpen(); wrapper.prepareAsync(); wrapper.postPrepare()
        val second=requireNotNull(wrapper.mesh)
        assertTrue(first!==second)
        wrapper.unload(); wrapper.unload()
        assertEquals(second.state,de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.UNLOADED)
    }

    fun `machine updates rebuild complete cached screen geometry`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val gui = renderer(Vec2f(482.0f, 279.5f))
        gui::session.forceSet(session)
        gui.context::session.forceSet(session)
        gui.context::queue.forceSet(Queue())
        gui.resolutionUpdate = false
        val layout = MachineLayout(5, listOf(MachineSlot(2, 50, 31), MachineSlot(3, 116, 31, false), MachineSlot(4, 10, 51)))
        val type = MachineContainer.type(ResourceLocation.of("test:machine"), layout)
        val container = MachineContainer(session, type, TextComponent("Machine"), 5, layout)
        val screen = MachineContainerScreen(gui, container)
        val mesh = GUIMeshElement(screen)
        try {
            val counts = mutableListOf<Int>()
            repeat(20) { revision ->
                container.machineState.update(MachineScreenSnapshot(revision + 1L, energy = MachineGaugeState(10000L - revision * 50L, 20000L), progress = MachineGaugeState(revision.toLong(), 200L)))
                screen.tick()
                mesh.prepareAsync()
                mesh.postPrepare()
                gui.context.queue.work()
                counts += screen.cache.data.size
                val currentMesh = mesh.mesh
                mesh.prepareAsync()
                assertEquals(screen.cache.data.size, counts.last(), "Idle frames must preserve the full cache")
                assertTrue(mesh.mesh === currentMesh, "Idle frames must reuse the existing GPU mesh")
            }
            assertTrue(counts.all { it >= 24 * (39 * 2 + 2 + 4) }, "Each rebuild must retain the complete inventory, title and gauges: $counts")
        } finally {
            mesh.mesh?.unload()
            mesh.unload()
        }
    }
    fun `chemical snapshot changes update the generic gauge while preserving idle retained geometry`() {
        IT.VERSION
        val session=createSession(version="1.20.4")
        val gui=renderer(Vec2f(482f,279.5f))
        gui::session.forceSet(session); gui.context::session.forceSet(session); gui.context::queue.forceSet(Queue())
        gui.resolutionUpdate=false
        val layout=MachineLayout(6,listOf(MachineSlot(2,10,31),MachineSlot(3,50,31),MachineSlot(4,116,31,false),MachineSlot(5,10,51)))
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:chemical_machine"),layout),TextComponent("Chemical machine"),5,layout)
        val screen=MachineContainerScreen(gui,container)
        val mesh=GUIMeshElement(screen)
        try {
            for((index,amount) in listOf(20L,10L,0L).withIndex()) {
                val chemical=de.bixilon.minosoft.data.container.machine.MachineChemicalState("reactant",ResourceLocation.of("test:chemical_domain"),if(amount==0L) null else ResourceLocation.of("test:reactant"),amount,1000L)
                container.machineState.update(MachineScreenSnapshot(index+1L,chemicals=listOf(chemical)))
                screen.tick(); mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
                val hit=requireNotNull(screen.getAt(Vec2f(10f,80.75f))).first as de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement
                assertEquals(hit.value,amount.toBigInteger()); assertEquals(hit.maximum,1000L.toBigInteger())
                assertTrue(screen.cache.data.size>1000)
                val current=mesh.mesh; mesh.prepareAsync(); assertTrue(mesh.mesh===current)
            }
        } finally { mesh.unload() }
    }

    fun `nine independent operations fit the expanded native panel and retain their own hit targets`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val gui = renderer(Vec2f(482f, 320f))
        gui::session.forceSet(session); gui.context::session.forceSet(session); gui.context::queue.forceSet(Queue())
        gui.resolutionUpdate = false
        val placements = List(9) { de.bixilon.minosoft.data.container.machine.MachineProcessPlacement("operation_$it", 27 + it * 19, 53) }
        val slots = (0 until 9).flatMap { listOf(MachineSlot(it * 2, 27 + it * 19, 31), MachineSlot(it * 2 + 1, 27 + it * 19, 75, false)) }
        val layout = MachineLayout(18, slots, panelWidth = 212, panelHeight = 207, inventoryX = 26, inventoryY = 123, processes = placements)
        val container = MachineContainer(session, MachineContainer.type(ResourceLocation.of("test:parallel"), layout), TextComponent("Parallel"), 1, layout, redstoneRequest = { _, _ -> false })
        val screen = MachineContainerScreen(gui, container)
        val mesh = GUIMeshElement(screen)
        try {
            repeat(3) { revision ->
                container.machineState.update(MachineScreenSnapshot(revision + 1L, processes = List(9) { index ->
                    de.bixilon.minosoft.data.container.machine.MachineProcessState("operation_$index", MachineGaugeState(index + revision.toLong(), 200))
                }))
                screen.tick(); mesh.prepareAsync(); mesh.postPrepare(); gui.context.queue.work()
                val centered = (screen.size - Vec2f(212f, 207f)) / 2f
                val origin = Vec2f(maxOf(centered.x, 152f), centered.y)
                assertTrue(origin.x - 148f >= 0f, "Sidebar controls remain on screen")
                for ((index, placement) in placements.withIndex()) {
                    val hit = requireNotNull(screen.getAt(origin + Vec2f(placement.x + 1f, placement.y + 1f))).first as de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement
                    assertEquals(hit.value, (index + revision.toLong()).toBigInteger())
                    assertEquals(hit.maximum, 200L.toBigInteger())
                }
                val retained = mesh.mesh; mesh.prepareAsync(); assertTrue(mesh.mesh === retained)
                assertTrue(screen.cache.data.size > 2000)
                val borderColor = de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme.BORDER.rgba
                val borders = (0 until screen.cache.data.size step 24).filter { screen.cache.data[it + 5].toRawBits() == borderColor }.map {
                    Vec2f((screen.cache.data[it] + 1f) * gui.halfSize.x, (1f - screen.cache.data[it + 1]) * gui.halfSize.y)
                }
                val expected = slots.map { Vec2f(it.x.toFloat(), it.y.toFloat()) } + List(36) { Vec2f(26f + it % 9 * 18f, 123f + (if (it < 27) it / 9 * 18f else 58f)) }
                assertEquals(expected.size, 54)
                for (slot in expected) { // the corners are open, so the upper edge starts one pixel in
                    val edge = origin + slot - Vec2f(0f, 1f)
                    assertTrue(borders.any { kotlin.math.abs(it.x - edge.x) < 0.01f && kotlin.math.abs(it.y - edge.y) < 0.01f }, "No frame around the slot at $slot: $borders")
                }
            }
        } finally { mesh.unload() }
    }

    fun `passive storage shows typed transfer controls and omits invisible energy targets`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val gui = renderer(Vec2f(482f, 279.5f))
        gui::session.forceSet(session); gui.context::session.forceSet(session); gui.context::queue.forceSet(Queue())
        gui.resolutionUpdate = false
        val requests = mutableListOf<Boolean>()
        val layout = MachineLayout(2, listOf(MachineSlot(0, 146, 19), MachineSlot(1, 146, 51, false)))
        val container = MachineContainer(session, MachineContainer.type(ResourceLocation.of("test:storage"), layout), TextComponent("Storage"), 1, layout,
            containerTransferRequest = { _, reverse -> requests += reverse; true })
        val snapshot = MachineScreenSnapshot(1, tanks = listOf(de.bixilon.minosoft.data.container.machine.MachineTankState("storage", ResourceLocation.of("minecraft:water"), 1000, 32000)),
            containerTransferMode = de.bixilon.minosoft.data.container.machine.ContainerTransferMode.BOTH)
        container.machineState.update(snapshot)
        val screen = MachineContainerScreen(gui, container)
        screen.poll(); screen.render(Vec2f.EMPTY, screen.cache, null)
        val origin = (screen.size - Vec2f(176f, 174f)) / 2f
        val buttonOrigin = origin + Vec2f(-148f, 116f)
        val next = requireNotNull(screen.getAt(buttonOrigin + Vec2f(1f))).first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
        val previous = requireNotNull(screen.getAt(buttonOrigin + Vec2f(1f, 25f))).first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
        assertEquals(next.text.toString(), "Both directions"); assertTrue(!next.disabled)
        next.submit(); previous.submit()
        assertEquals(requests, listOf(false, true)); assertTrue(container.machineState.snapshot === snapshot)
        assertTrue(screen.getAt(origin + Vec2f(17f, 69f))?.first !is de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement)
        container.machineState.update(snapshot.copy(revision = 2, containerTransferMode = de.bixilon.minosoft.data.container.machine.ContainerTransferMode.FILL_CONTAINERS))
        screen.poll(); assertEquals(next.text.toString(), "Fill containers")
    }

    fun `resource gauges and energy ports use separate sidebar pages with matching hit targets`() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val gui = renderer(Vec2f(482f,279.5f))
        gui::session.forceSet(session);gui.context::session.forceSet(session);gui.resolutionUpdate = false
        val requests = mutableListOf<de.bixilon.minosoft.data.container.machine.MachinePortSide>()
        val control = object : de.bixilon.minosoft.data.container.machine.MachinePortControl {
            override fun snapshot(container: MachineContainer) = de.bixilon.minosoft.data.container.machine.MachinePortConfiguration(ResourceLocation.of("test:energy"),List(6) { de.bixilon.minosoft.data.container.machine.MachinePortMode.INPUT })
            override fun configure(container: MachineContainer, side: de.bixilon.minosoft.data.container.machine.MachinePortSide, action: de.bixilon.minosoft.data.container.machine.MachinePortAction): Boolean { requests += side;return true }
        }
        val layout = MachineLayout(1,listOf(MachineSlot(0,50,31)))
        val container = MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:sidebar"),layout),TextComponent("Sidebar"),1,layout,portControl = control)
        container.machineState.update(MachineScreenSnapshot(1,chemicals = listOf(de.bixilon.minosoft.data.container.machine.MachineChemicalState("gas",ResourceLocation.of("test:gas"),ResourceLocation.of("test:hydrogen"),500,1000))))
        val screen = MachineContainerScreen(gui,container);screen.tick();screen.poll()
        gui.context::queue.forceSet(Queue())
        val mesh = GUIMeshElement(screen)
        fun verifyUploadedGeometry() {
            screen.tick();mesh.prepareAsync();mesh.postPrepare();gui.context.queue.work()
            val current = requireNotNull(mesh.mesh)
            val quads = screen.cache.data.size / 24
            val indices = quads * if (current.buffer.primitive == de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes.TRIANGLE) 6 else 4
            assertEquals(current.buffer.vertices,indices,"Uploaded indices must cover exactly the current page geometry")
        }
        try {
        verifyUploadedGeometry()

        val origin = Vec2f(152f,(screen.size.y-layout.panelHeight)/2f)
        val tab = requireNotNull(screen.getAt(origin+Vec2f(-147f,1f))).first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
        assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(tab.text).message,"Ports")
        val gaugePosition = origin+Vec2f(-142f,49f)
        assertTrue(screen.getAt(gaugePosition)?.first is de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement)
        tab.submit();verifyUploadedGeometry();assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(tab.text).message,"Resources")
        assertTrue(screen.getAt(gaugePosition)?.first !is de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement)
        val bottom = requireNotNull(screen.getAt(origin+Vec2f(-147f,115f))).first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
        bottom.submit();assertEquals(requests,listOf(de.bixilon.minosoft.data.container.machine.MachinePortSide.BOTTOM))
        tab.submit();verifyUploadedGeometry();assertTrue(screen.getAt(gaugePosition)?.first is de.bixilon.minosoft.gui.rendering.gui.elements.gauge.GaugeElement)
        } finally { mesh.unload() }
    }

    fun `four wide chemical rows retain an acknowledged disposal control inside the viewport`() {
        IT.VERSION
        val session = createSession(version = "1.20.4");val gui = renderer(Vec2f(482f,279.5f))
        gui::session.forceSet(session);gui.context::session.forceSet(session);gui.resolutionUpdate = false
        var requests = 0
        val control = object : de.bixilon.minosoft.data.container.machine.MachinePortControl {
            override fun snapshot(container: MachineContainer): de.bixilon.minosoft.data.container.machine.MachinePortConfiguration? = null
            override fun configure(container: MachineContainer,side: de.bixilon.minosoft.data.container.machine.MachinePortSide,action: de.bixilon.minosoft.data.container.machine.MachinePortAction) = false
        }
        val layout = MachineLayout(2,listOf(MachineSlot(0,16,18),MachineSlot(1,16,50)))
        val container = MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:chemical_storage"),layout),TextComponent("Chemicals"),1,layout,
            redstoneRequest = { _,_ -> false },portControl = control,resourceDisposalRequest = { requests++;true })
        val initial = MachineScreenSnapshot(1,chemicals = listOf("gas","infusion","pigment","slurry").mapIndexed { index,domain ->
            de.bixilon.minosoft.data.container.machine.MachineChemicalState(domain,ResourceLocation.of("test:$domain"),if(index == 0) ResourceLocation.of("test:chemical") else null,if(index == 0) Long.MAX_VALUE else 0L,Long.MAX_VALUE)
        },redstoneMode = de.bixilon.minosoft.data.container.machine.MachineRedstoneMode.IGNORED,
            resourceDisposalMode = de.bixilon.minosoft.data.container.machine.MachineResourceDisposalMode.RETAIN)
        container.machineState.update(initial)
        val screen = MachineContainerScreen(gui,container);screen.tick();screen.poll()
        val origin = Vec2f(152f,(screen.size.y-layout.panelHeight)/2f)
        val point = origin + Vec2f(-147f,209f)
        val hit = requireNotNull(screen.getAt(point))
        val button = hit.first as de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
        assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button.text).message,"Discard: none")
        assertTrue(point.y - hit.second.y + button.size.y <= screen.size.y)
        button.submit();assertEquals(requests,1);assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button.text).message,"Discard: none")
        container.machineState.update(initial.copy(revision = 2,resourceDisposalMode = de.bixilon.minosoft.data.container.machine.MachineResourceDisposalMode.ALL));assertTrue(screen.poll())
        assertEquals(de.bixilon.minosoft.data.text.ChatComponent.of(button.text).message,"Discard: all")
        screen.onClose()
    }

}
