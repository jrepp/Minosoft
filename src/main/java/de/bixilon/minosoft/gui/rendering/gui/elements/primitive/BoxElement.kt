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

package de.bixilon.minosoft.gui.rendering.gui.elements.primitive

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter

/** A box in the style of the menus, for elements that need a background. */
class BoxElement(
    guiRenderer: GUIRenderer,
    size: Vec2f,
    private val top: RGBAColor = GuiTheme.CONTAINER_TOP,
    private val bottom: RGBAColor = GuiTheme.CONTAINER_BOTTOM,
    private val border: RGBAColor = GuiTheme.BORDER,
    private val lip: Float = 1.0f,
) : Element(guiRenderer, 1) {
    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = value
            cacheUpToDate = false
        }

    init {
        this.size = size
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (size.x <= 0.0f || size.y <= 0.0f) return
        ThemePainter(consumer, options).box(offset, size, top, bottom, border, lip, shine = lip > 0.0f)
    }

    override fun forceSilentApply() = Unit
    override fun silentApply(): Boolean = false

    companion object {
        /** A dark field: a slot, a search field or a preview. */
        fun field(guiRenderer: GUIRenderer, size: Vec2f) = BoxElement(guiRenderer, size, GuiTheme.SLOT_TOP, GuiTheme.SLOT_BOTTOM, lip = 0.0f)
        fun control(guiRenderer: GUIRenderer, size: Vec2f, hovered: Boolean = false) = BoxElement(guiRenderer, size, GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, if (hovered) GuiTheme.ACCENT else GuiTheme.BORDER)
        fun primary(guiRenderer: GUIRenderer, size: Vec2f, hovered: Boolean = false) = BoxElement(guiRenderer, size, GuiTheme.ACCENT_TOP, GuiTheme.ACCENT_BOTTOM, if (hovered) GuiTheme.TEXT else GuiTheme.ACCENT)
    }
}
