/*
 * Minosoft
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

package de.bixilon.minosoft.modding.api.ui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.renderer.drawable.AsyncDrawable
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.Screen
import de.bixilon.minosoft.gui.rendering.gui.input.ModifierKeys
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import de.bixilon.minosoft.util.system.SystemUtil

/** Shows a [UiScreen]. One that throws is closed and not called again. */
class UiScreenElement(
    gui: GUIRenderer,
    private val owner: String,
    private val screen: UiScreen,
    private val closer: (UiScreenElement) -> Unit,
) : Screen(gui), AsyncDrawable, UiHost {
    var failed = false
        private set
    private var window: Vec2f? = null
    private var pointer = Vec2f.EMPTY

    override val hidesHud: Boolean get() = !failed && screen.hidesHud
    override var canPop: Boolean = true

    private fun guarded(redraw: Boolean = true, action: () -> Unit) {
        if (failed) return
        try {
            action()
            canPop = !screen.capturesBack
        } catch (error: Exception) {
            failed = true
            canPop = true
            Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) {
                "MOD_UI_FAILED owner=$owner screen=${screen::class.java.name} error=${error::class.java.simpleName}: ${error.message}"
            }
            closer(this)
        }
        if (redraw) cacheUpToDate = false
    }

    private fun resize() {
        val size = guiRenderer.scaledSize
        if (window == size) return
        window = size
        screen.resize(size.x, size.y)
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        if (window != null) guarded { resize() }
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        guarded(redraw = false) { UiCanvas(guiRenderer, consumer, options).translate(offset.x, offset.y, screen::draw) }
    }

    override fun drawAsync() {
        if (!failed && screen.animated) cacheUpToDate = false
    }

    override fun tick() {
        super.tick()
        var changed = false
        guarded(redraw = false) { changed = screen.update() }
        if (changed) cacheUpToDate = false
    }

    override fun onOpen() {
        super.onOpen()
        guarded {
            resize()
            screen.open(this)
        }
    }

    override fun onClose() {
        super.onClose()
        guarded { screen.close() }
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = position
        guarded { screen.move(position.x, position.y) }
        return true
    }

    override fun onMouseLeave(): Boolean {
        guarded { screen.leave() }
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        pointer = position
        guarded {
            when (action) {
                MouseActions.PRESS -> screen.press(position.x, position.y, button)
                MouseActions.RELEASE -> screen.release(position.x, position.y, button)
            }
        }
        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        guarded { screen.scroll(position.x, position.y, scrollOffset.x, scrollOffset.y) }
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ESCAPE) {
            // The binding that closes screens runs after this one. It has to see the state before [UiScreen.back].
            if (type == KeyChangeTypes.RELEASE && !failed && screen.capturesBack) {
                guarded { screen.back() }
                canPop = false
            }
            return true
        }
        if (type != KeyChangeTypes.RELEASE) guarded { screen.key(key) }
        return true
    }

    override fun onCharPress(char: Int): Boolean {
        guarded { screen.character(char) }
        return true
    }

    override fun held(key: ModifierKeys) = guiRenderer.isKeyDown(key)

    override fun clipboard() = SystemUtil.api?.getClipboard()
    override fun copy(text: String) {
        SystemUtil.api?.setClipboard(text)
    }

    override fun open(screen: UiScreen) = UiScreens.show(guiRenderer, owner, screen)

    override fun close() = closer(this)
}
