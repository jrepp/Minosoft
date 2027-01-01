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
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** The name of a section, or a note between the settings. */
class HeadingRow(guiRenderer: GUIRenderer, text: String, color: RGBAColor) : Element(guiRenderer) {
    private val text = TextElement(guiRenderer, text, background = null, properties = TextRenderProperties(fallbackColor = color))

    override fun silentApply(): Boolean {
        forceSilentApply()
        return false
    }

    override fun forceSilentApply() {
        _size = Vec2f(maxOf(prefMaxSize.x, 1.0f), HEIGHT)
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        text.render(offset + Vec2f(SettingRow.PADDING, HEIGHT - text.size.y - 2.0f), consumer, options)
    }

    private companion object {
        const val HEIGHT = 19.0f
    }
}
