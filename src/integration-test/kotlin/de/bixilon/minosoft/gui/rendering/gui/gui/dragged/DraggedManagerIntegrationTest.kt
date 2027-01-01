/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.dragged

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test

class DraggedManagerIntegrationTest {
    @Test fun `replacing and clearing a cursor drag retire its mesh and reject late preparation`() {
        IT.VERSION
        val gui = GuiRenderTestUtil.create();gui.context::queue.forceSet(Queue())
        gui::gui.forceSet(de.bixilon.minosoft.gui.rendering.gui.gui.GUIManager(gui))
        gui::dragged.forceSet(DraggedManager(gui))
        gui::currentMousePosition.forceSet(de.bixilon.kutil.observer.DataObserver(Vec2f.EMPTY))
        var cursor = de.bixilon.minosoft.gui.rendering.system.window.CursorModes.NORMAL
        val windowType = de.bixilon.minosoft.gui.rendering.system.window.Window::class.java
        gui.context::window.forceSet(java.lang.reflect.Proxy.newProxyInstance(windowType.classLoader,arrayOf(windowType)) { _,method,args ->
            when(method.name) {
                "getCursorMode" -> cursor
                "setCursorMode" -> { cursor = args[0] as de.bixilon.minosoft.gui.rendering.system.window.CursorModes;null }
                else -> error("Unexpected cursor fixture call: ${method.name}")
            }
        })
        val first = Fixture(gui);val second = Fixture(gui)
        try {
            first.show();first.show()
            val firstWrapper = requireNotNull(gui.dragged.element)
            firstWrapper.prepareAsync();firstWrapper.postPrepare();gui.context.queue.work()
            val firstMesh = requireNotNull(firstWrapper.mesh);assertEquals(firstMesh.state,MeshStates.LOADED);assertEquals(first.starts,1)
            second.show();assertEquals(first.ends,1);assertNull(firstWrapper.mesh)
            firstWrapper.prepareAsync();assertNull(firstWrapper.mesh)
            gui.context.queue.work();assertEquals(firstMesh.state,MeshStates.UNLOADED)
            val secondWrapper = requireNotNull(gui.dragged.element)
            secondWrapper.prepareAsync();secondWrapper.postPrepare();gui.context.queue.work()
            val secondMesh = requireNotNull(secondWrapper.mesh);assertNotNull(secondMesh)
            second.close();second.close();assertEquals(second.ends,1);assertNull(gui.dragged.element)
            secondWrapper.prepareAsync();assertNull(secondWrapper.mesh)
            gui.context.queue.work();assertEquals(secondMesh.state,MeshStates.UNLOADED)
        } finally { gui.dragged.element = null;gui.context.queue.work() }
    }
    private class Fixture(gui: GUIRenderer) : Dragged(gui) {
        private val background = ColorElement(gui,Vec2f(16f,16f),RGBAColor(80,100,120,255))
        var starts = 0
        var ends = 0
        init { _size = Vec2f(16f,16f) }
        override fun forceSilentApply() { cacheUpToDate = false }
        override fun onDragStart(position: Vec2f,target: Element?) { starts++ }
        override fun onDragEnd(position: Vec2f,target: Element?) { ends++ }
        override fun forceRender(offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?) { background.render(offset,consumer,options) }
    }
}
