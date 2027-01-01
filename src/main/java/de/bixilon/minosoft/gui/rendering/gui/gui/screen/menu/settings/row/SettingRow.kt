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

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.row

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.settings.model.Setting
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.HoverLight
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.renderer.drawable.AsyncDrawable
import de.bixilon.minosoft.gui.rendering.system.window.CursorShapes

/** One line of the settings screen: a name on the left and what it is set to on the right. */
abstract class SettingRow<T : Setting>(
    guiRenderer: GUIRenderer,
    val setting: T,
    private val host: SettingRowHost,
) : Element(guiRenderer), AsyncDrawable {
    protected val light = HoverLight()
    private val name = TextElement(guiRenderer, setting.name, background = null)
    private val value = TextElement(guiRenderer, "", background = null)
    private val accentValue = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(fallbackColor = GuiTheme.ACCENT))
    private val dangerValue = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(fallbackColor = GuiTheme.DANGER))

    override val canFocus get() = true

    protected abstract fun renderControl(offset: Vec2f, painter: ThemePainter, consumer: GuiVertexConsumer, options: GUIVertexOptions?)

    /** Does the obvious thing: toggle, next option, run */
    protected abstract fun activate()

    protected open fun press(x: Float) = activate()

    /** Left and right arrow */
    open fun move(steps: Int) = Unit

    fun submit() {
        activate()
        refresh()
    }

    fun refresh() {
        cacheUpToDate = false
    }

    /** As wide as the panel it is in. That asks for it while it places its rows, so there is nobody to tell about it. */
    override fun silentApply(): Boolean {
        forceSilentApply()
        return false
    }

    override fun forceSilentApply() {
        _size = Vec2f(maxOf(prefMaxSize.x, MINIMUM_WIDTH), HEIGHT)
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val painter = ThemePainter(consumer, options)
        if (light.level > 0.0f) painter.fill(offset, size, GuiTheme.SHINE.with(alpha = light.level * HOVER_ALPHA))
        if (setting.changed) painter.fill(offset + Vec2f(0.0f, 3.0f), Vec2f(1.0f, HEIGHT - 6.0f), GuiTheme.ACCENT)
        name.render(offset + Vec2f(PADDING, (HEIGHT - name.size.y) / 2), consumer, options)
        renderControl(offset + Vec2f(size.x - CONTROL_WIDTH - PADDING, (HEIGHT - CONTROL_HEIGHT) / 2), painter, consumer, options)
    }

    /** Text in the middle of a part of the control, which starts at [x] and is [width] wide */
    protected fun renderText(text: String, offset: Vec2f, x: Float, width: Float, consumer: GuiVertexConsumer, options: GUIVertexOptions?, color: TextColor = TextColor.NORMAL) {
        val element = when (color) {
            TextColor.NORMAL -> value
            TextColor.ACCENT -> accentValue
            TextColor.DANGER -> dangerValue
        }
        element.text = text
        element.render(offset + Vec2f(x + (width - element.size.x) / 2, (CONTROL_HEIGHT - element.size.y) / 2), consumer, options)
    }

    override fun drawAsync() {
        if (light.advance()) cacheUpToDate = false
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        light.enter(position.x)
        host.onHover(setting)
        context.window.cursorShape = CursorShapes.HAND
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        light.move(position.x)
        cacheUpToDate = false
        return true
    }

    override fun onMouseLeave(): Boolean {
        light.leave()
        host.onHover(null)
        context.window.resetCursor()
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action != MouseActions.PRESS) return true
        when (button) {
            MouseButtons.LEFT -> {
                val x = position.x - (size.x - CONTROL_WIDTH - PADDING)
                if (x in 0.0f..CONTROL_WIDTH) press(x)
            }

            MouseButtons.RIGHT -> setting.reset()
            else -> return true
        }
        host.onChange()
        refresh()
        return true
    }

    protected enum class TextColor { NORMAL, ACCENT, DANGER }

    companion object {
        const val HEIGHT = 18.0f
        const val CONTROL_WIDTH = 130.0f
        const val CONTROL_HEIGHT = 14.0f
        const val PADDING = 6.0f
        private const val MINIMUM_WIDTH = 160.0f
        private const val HOVER_ALPHA = 0.08f
    }
}

interface SettingRowHost {
    fun onHover(setting: Setting?)
    fun onChange()

    /** Is this the row that waits for a key? */
    fun isCapturing(row: KeyRow): Boolean
    fun capture(row: KeyRow)
    fun hasConflict(row: KeyRow): Boolean
}
