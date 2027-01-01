/*
 * Minosoft
 * Copyright (C) 2020-2023 Moritz Zwerger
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
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.HoverLight
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.renderer.drawable.AsyncDrawable

open class ButtonElement(
    guiRenderer: GUIRenderer,
    text: Any,
    disabled: Boolean = false,
    style: ButtonStyles = ButtonStyles.NORMAL,
    var onSubmit: () -> Unit,
) : AbstractButtonElement(guiRenderer, text, disabled), AsyncDrawable {
    private val light = HoverLight()
    var style = style
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }

    private val atlas = guiRenderer.atlas[ATLAS]
    override val disabledAtlas = atlas?.get("disabled")
    override val normalAtlas = atlas?.get("normal")
    override val hoveredAtlas = atlas?.get("hovered")

    override fun renderBackground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val painter = ThemePainter(consumer, options)
        painter.box(offset, size, style.top, style.bottom, style.border.mix(style.hoveredBorder, light.level), LIP)
        painter.light(offset, size, light, style.hoveredBorder)
    }

    override fun drawAsync() {
        if (light.advance()) cacheUpToDate = false
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        // The keyboard has no position; light the middle then.
        if (!disabled) light.enter(if (absolute == Vec2f.EMPTY) size.x / 2 else position.x)
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        light.move(position.x)
        cacheUpToDate = false
        return super.onMouseMove(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        light.leave()
        return super.onMouseLeave()
    }
    override fun submit() {
        onSubmit()
    }

    companion object {
        private const val LIP = 2.0f
        val ATLAS = minecraft("elements/button")
    }
}
