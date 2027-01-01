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

package de.bixilon.minosoft.gui.rendering.gui.elements.input.button

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.gui.AbstractLayout
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.renderer.drawable.AsyncDrawable
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
/** Buttons of equal width side by side. Tab reaches the row, the left and right arrows move within it. */
class ButtonRowElement(
    guiRenderer: GUIRenderer,
    private val buttons: List<ButtonElement>,
) : Element(guiRenderer), AbstractLayout<Element>, AsyncDrawable {
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null
    private var arranging = false

    override val canFocus: Boolean get() = buttons.any { it.canFocus }

    override var size: Vec2f
        get() = super.size
        set(value) {
            arrange(value.x)
            super.size = Vec2f(value.x, buttons.maxOf { it.size.y })
        }

    private val buttonWidth: Float get() = (_size.x - (buttons.size - 1) * GAP) / buttons.size

    init {
        require(buttons.isNotEmpty()) { "A button row needs buttons." }
        for (button in buttons) button.parent = this
        _size = Vec2f(buttons.sumOf { it.size.x.toDouble() }.toFloat(), buttons.maxOf { it.size.y })
    }

    private fun arrange(width: Float) {
        arranging = true
        val each = (width - (buttons.size - 1) * GAP) / buttons.size
        for (button in buttons) button.size = Vec2f(each, button.size.y)
        arranging = false
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        for ((index, button) in buttons.withIndex()) {
            button.render(offset + Vec2f(index * (buttonWidth + GAP), 0.0f), consumer, options)
        }
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val step = buttonWidth + GAP
        val index = (position.x / step).toInt()
        val button = buttons.getOrNull(index) ?: return null
        val x = position.x - index * step
        if (x < 0.0f || x >= buttonWidth) return null
        return Pair(button, Vec2f(x, position.y))
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        val direction = when (key) {
            KeyCodes.KEY_LEFT -> -1
            KeyCodes.KEY_RIGHT -> 1
            else -> return super<AbstractLayout>.onKey(key, type)
        }
        if (type == KeyChangeTypes.RELEASE) return true
        var index = buttons.indexOfFirst { it === activeElement } + direction
        while (index in buttons.indices && !buttons[index].canFocus) index += direction
        val next = buttons.getOrNull(index) ?: return true
        activeElement?.onMouseLeave()
        next.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        activeElement = next
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = super<AbstractLayout>.onMouseEnter(position, absolute)
    override fun onMouseMove(position: Vec2f, absolute: Vec2f) = super<AbstractLayout>.onMouseMove(position, absolute)
    override fun onMouseLeave() = super<AbstractLayout>.onMouseLeave()

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
        if (!arranging) parent?.onChildChange(this)
    }

    override fun drawAsync() {
        for (button in buttons) button.drawAsync()
    }

    override fun tick() {
        for (button in buttons) button.tick()
    }

    override fun onClose() {
        for (button in buttons) button.onClose()
        onMouseLeave()
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    private companion object {
        const val GAP = 5.0f
    }
}
