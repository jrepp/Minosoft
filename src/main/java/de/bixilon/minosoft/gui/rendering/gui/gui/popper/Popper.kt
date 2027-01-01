/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.popper

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.LayoutedElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter

abstract class Popper(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    val background: Boolean = true,
) : Element(guiRenderer), LayoutedElement {
    /** Between the border and the content. */
    protected val padding = if (background) Vec2f(PADDING, PADDING) else Vec2f.EMPTY
    open var dead = false
    override var layoutOffset: Vec2f = EMPTY
        protected set
    var position = position
        set(value) {
            if (field == value) {
                return
            }
            field = value
            forceApply()
        }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (background) {
            ThemePainter(consumer, options).box(offset, size, GuiTheme.POPUP_TOP, GuiTheme.POPUP_BOTTOM, GuiTheme.BORDER, 0.0f)
        }
    }

    override fun forceSilentApply() {
        layoutOffset = place(position, size, guiRenderer.scaledSize)
        cacheUpToDate = false
    }


    protected open fun place(position: Vec2f, size: Vec2f, window: Vec2f) = PopperPlacement.above(position, size, window)

    fun show() {
        guiRenderer.popper += this
    }

    fun hide() {
        dead = true
    }

    companion object {
        private val EMPTY = Vec2f.EMPTY
        private const val PADDING = 5.0f
    }
}
