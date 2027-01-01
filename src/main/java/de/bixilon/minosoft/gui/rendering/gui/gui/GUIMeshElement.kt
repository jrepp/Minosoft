/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.gui.dragged.Dragged
import de.bixilon.minosoft.gui.rendering.gui.hud.HUDElement
import de.bixilon.minosoft.gui.rendering.gui.hud.Skippable
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.mesh.GuiMeshBuilder
import de.bixilon.minosoft.gui.rendering.input.count.MouseClickCounter
import de.bixilon.minosoft.gui.rendering.renderer.drawable.AsyncDrawable
import de.bixilon.minosoft.gui.rendering.renderer.drawable.Drawable
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import de.bixilon.minosoft.util.Initializable
import de.bixilon.minosoft.util.collections.floats.FloatListUtil
import de.bixilon.minosoft.util.collections.ints.IntListUtil

open class GUIMeshElement<T : Element>(
    val element: T,
) : HUDElement, AsyncDrawable, Drawable {
    override val guiRenderer: GUIRenderer = element.guiRenderer
    override val context: RenderContext = guiRenderer.context
    private val clickCounter = MouseClickCounter()
    private val data = FloatListUtil.direct(1024, false)
    private val index = IntListUtil.direct(1024 / 4, false)
    private val meshOwner=GuiMeshOwnership { task ->
        if(Thread.currentThread()===context.thread) task() else context.queue += task
    }
    var mesh: Mesh?
        get()=meshOwner.current
        set(value) { meshOwner.replace(value) }
    override val skip get() = if (element is Skippable) element.skip else false
    protected var lastRevision: Long
        get()=meshOwner.revision
        set(value) { meshOwner.revision=value }
    protected var lastPosition: Vec2f? = null
    protected var lastDragPosition: Vec2f? = null
    protected var dragged = false
    override var enabled = true
        set(value) {
            if (field == value) {
                return
            }
            field = value
            if (!value && state != ElementStates.CLOSED) {
                onClose()
            }
        }
    var state: ElementStates = ElementStates.CLOSED
        private set

    override val activeWhenHidden: Boolean
        get() = element.activeWhenHidden
    override val canPop: Boolean
        get() = element.canPop

    override fun tick() {
        element.tick()
    }

    override fun init() {
        if (element is Initializable) {
            element.init()
        }
    }

    override fun postInit() {
        if (element is Initializable) {
            element.postInit()
        }
    }

    fun prepare() = Unit

    fun prepareAsync(offset: Vec2f) {
        val epoch=meshOwner.epoch() ?: return
        // Retained geometry belongs to the element. Baking an upload buffer rewinds
        // its native storage, so it must not alias the persistent element cache.
        element.render(offset, element.cache, null)
        val revision = element.cache.revision
        if (revision != lastRevision) {
            val builder = GuiMeshBuilder(context, guiRenderer.halfSize, this.data, this.index)
            builder.add(element.cache)
            builder.fixIndex()
            val data = builder._data
            val candidate=if(data==null || data.isEmpty) null else builder.bake()
            meshOwner.publish(epoch,candidate,revision)
        }
    }

    open fun postPrepare() {
        val mesh = this.mesh ?: return

        if (mesh.state == MeshStates.PREPARING) {
            mesh.load()
        }
    }

    open fun prepareAsync() {
        prepareAsync(Vec2f.EMPTY)
    }

    override fun draw() {
        if (element is Drawable) {
            element.draw()
        }
    }

    override fun drawAsync() {
        if (element is AsyncDrawable) {
            element.drawAsync()
        }
    }

    override fun onCharPress(char: Int): Boolean {
        return element.onCharPress(char)
    }

    override fun onMouseMove(position: Vec2f): Boolean {
        lastPosition = position
        return element.onMouseMove(position, position)
    }

    override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
        val mouseButton = MouseButtons[code] ?: return element.onKey(code, change)
        val position = (lastPosition ?: return false)

        val mouseAction = MouseActions[change] ?: return false

        return element.onMouseAction(position, mouseButton, mouseAction, clickCounter.getClicks(mouseButton, mouseAction, position, now()))
    }

    override fun onScroll(scrollOffset: Vec2f): Boolean {
        val position = (lastPosition ?: return false)
        return element.onScroll(position, scrollOffset)
    }

    override fun onDragMove(position: Vec2f, dragged: Dragged): Element? {
        lastDragPosition = position
        if (!this.dragged) {
            this.dragged = true
            return element.onDragEnter(position, position, dragged)
        }
        return element.onDragMove(position, position, dragged)
    }

    override fun onDragKey(type: KeyChangeTypes, key: KeyCodes, dragged: Dragged): Element? {
        val mouseButton = MouseButtons[key] ?: return element.onDragKey(key, type, dragged)
        val position = (lastDragPosition ?: return null)

        val mouseAction = MouseActions[type] ?: return null

        return element.onDragMouseAction(position, mouseButton, mouseAction, clickCounter.getClicks(mouseButton, mouseAction, position, now()), dragged)
    }

    override fun onDragScroll(scrollOffset: Vec2f, dragged: Dragged): Element? {
        return element.onDragScroll(lastDragPosition ?: return null, scrollOffset, dragged)
    }

    override fun onDragChar(char: Int, dragged: Dragged): Element? {
        return element.onDragChar(char.toChar(), dragged)
    }


    override fun onClose() {
        check(state != ElementStates.CLOSED) { "Element not active!" }
        state = ElementStates.CLOSED
        meshOwner.invalidate()
        element.onClose()
        element.onMouseLeave()
        lastPosition = null
    }

    override fun onOpen() {
        check(state != ElementStates.OPENED) { "Element already active!" }
        state = ElementStates.OPENED
        meshOwner.resume()
        element.onOpen()
        onMouseMove(guiRenderer.currentMousePosition)
    }

    override fun onHide() {
        check(state == ElementStates.OPENED) { "Can not hide in $state" }
        state = ElementStates.HIDDEN
        element.onHide()
        element.onMouseLeave()
    }

    private var dataReleased=false
    private var indexReleased=false
    override fun unload() {
        var failure: Throwable?=null
        fun attempt(action: ()->Unit) {
            try { action() } catch(error: Throwable) { failure?.addSuppressed(error) ?: run { failure=error } }
        }
        attempt { meshOwner.close() }
        attempt { if(!dataReleased) { data.free(); dataReleased=true; this::data.forceSet(null) } }
        attempt { if(!indexReleased) { index.free(); indexReleased=true; this::index.forceSet(null) } }
        failure?.let { throw it }
    }
}
