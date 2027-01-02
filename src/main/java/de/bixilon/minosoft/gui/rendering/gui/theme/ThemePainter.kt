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

package de.bixilon.minosoft.gui.rendering.gui.theme

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/** Draws the theme's surfaces. Shades change in whole pixels, like the game's own art. */
class ThemePainter(
    private val consumer: GuiVertexConsumer,
    private val options: GUIVertexOptions?,
) {
    private fun rect(x: Float, y: Float, width: Float, height: Float, color: RGBAColor) {
        if (width <= 0.0f || height <= 0.0f || color.alpha == 0) return
        consumer.addQuad(Vec2f(x, y), Vec2f(x + width, y + height), color, options)
    }

    fun fill(start: Vec2f, size: Vec2f, color: RGBAColor) = rect(start.x, start.y, size.x, size.y, color)

    /** A raised box with cut corners, lit from above. [lip] is the height of its dark lower edge. */
    fun box(start: Vec2f, size: Vec2f, top: RGBAColor, bottom: RGBAColor, border: RGBAColor, lip: Float, shine: Boolean = true) {
        val width = size.x - 2.0f
        val height = size.y - 2.0f
        val bands = bands(height)
        val step = height / bands
        for (band in 0 until bands) {
            rect(start.x + 1.0f, start.y + 1.0f + band * step, width, step, top.mix(bottom, band / maxOf(bands - 1.0f, 1.0f)))
        }
        if (shine) rect(start.x + 1.0f, start.y + 1.0f, width, 1.0f, GuiTheme.SHINE)
        rect(start.x + 1.0f, start.y + size.y - 1.0f - lip, width, lip, GuiTheme.SHADE)

        rect(start.x + 1.0f, start.y, width, 1.0f, border)
        rect(start.x + 1.0f, start.y + size.y - 1.0f, width, 1.0f, border)
        rect(start.x, start.y + 1.0f, 1.0f, height, border)
        rect(start.x + size.x - 1.0f, start.y + 1.0f, 1.0f, height, border)
    }

    /** What can be clicked, like a button. */
    fun control(start: Vec2f, size: Vec2f, hovered: Boolean, disabled: Boolean) {
        if (disabled) return box(start, size, GuiTheme.CONTROL_BOTTOM, GuiTheme.TRACK, GuiTheme.BORDER, 1.0f, shine = false)
        box(start, size, GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, if (hovered) GuiTheme.ACCENT else GuiTheme.BORDER, 2.0f)
    }

    fun switch(start: Vec2f, size: Vec2f, on: Boolean, hovered: Boolean = false, disabled: Boolean = false) {
        val border = if (on || hovered) GuiTheme.ACCENT else GuiTheme.BORDER
        when {
            disabled -> control(start, size, hovered, disabled)
            on -> box(start, size, GuiTheme.ACCENT_TOP, GuiTheme.ACCENT_BOTTOM, border, 1.0f)
            else -> box(start, size, GuiTheme.CONTROL_BOTTOM, GuiTheme.TRACK, border, 1.0f)
        }
        val knob = size.x * 0.4f
        fill(start + Vec2f(if (on) size.x - knob - 2.0f else 2.0f, 2.0f), Vec2f(knob, size.y - 4.0f), if (on && !disabled) GuiTheme.TEXT else GuiTheme.TEXT_MUTED)
    }

    /** What holds an item at [start]. Items stand one pixel inside. */
    fun slot(start: Vec2f, size: Vec2f) = box(start - 1.0f, size + 1.0f, GuiTheme.SLOT_TOP, GuiTheme.SLOT_BOTTOM, GuiTheme.BORDER, 0.0f, shine = false)

    fun slot(start: Vec2f, size: Vec2f, color: RGBAColor) = fill(start - 1.0f, size + 1.0f, color)

    /** Common inventory surfaces. Keep the slot coordinates and their hit targets intact. */
    fun inventoryPanel(start: Vec2f, size: Vec2f, inset: Float = 0f) =
        box(start - inset, size + inset * 2f, GuiTheme.CONTAINER_TOP, GuiTheme.CONTAINER_BOTTOM, GuiTheme.BORDER, 1f)

    /** Around the chosen one of several slots. */
    fun selected(start: Vec2f, size: Vec2f) {
        box(start, size, GuiTheme.ACCENT.with(alpha = 0x48), GuiTheme.ACCENT.with(alpha = 0x18), GuiTheme.ACCENT, 0.0f, shine = false)
        box(start - 1.0f, size + 2.0f, GuiTheme.NOTHING, GuiTheme.NOTHING, GuiTheme.ACCENT.with(alpha = 0x50), 0.0f, shine = false)
    }

    /** Over the tinted picture of a container: light from above and a border. */
    fun container(start: Vec2f, size: Vec2f) = box(start, size, GuiTheme.NOTHING, GuiTheme.SHADE.with(alpha = 0x70), GuiTheme.BORDER, 1.0f)

    /** The light around the pointer and the passing glint, inside a [box] of the same place and size. */
    fun light(start: Vec2f, size: Vec2f, light: HoverLight, color: RGBAColor) {
        val width = size.x - 2.0f
        val height = size.y - 2.0f
        if (light.level > 0.0f) {
            var x = 0.0f
            while (x < width) {
                val column = minOf(LIGHT_STEP, width - x)
                val near = falloff(x + column / 2 + 1.0f - light.x, LIGHT_REACH)
                rect(start.x + 1.0f + x, start.y + 1.0f, column, height, color.with(alpha = near * light.level * LIGHT_ALPHA))
                x += column
            }
        }
        val glint = light.glint ?: return
        val rows = ceil(height / GLINT_STEP).toInt()
        val travel = width + GLINT_WIDTH + rows * GLINT_STEP
        for (row in 0 until rows) {
            // Lower rows trail behind, which slants the glint.
            val left = glint * travel - GLINT_WIDTH - row * GLINT_STEP
            val from = left.coerceIn(0.0f, width)
            val to = (left + GLINT_WIDTH).coerceIn(0.0f, width)
            val y = row * GLINT_STEP
            rect(start.x + 1.0f + from, start.y + 1.0f + y, to - from, minOf(GLINT_STEP, height - y), GuiTheme.GLINT)
        }
    }

    /** A faint pool of light on a panel, in stepped rings. */
    fun pool(start: Vec2f, size: Vec2f, center: Vec2f) {
        for (radius in POOL_RINGS) {
            var y = -radius
            while (y < radius) {
                val half = sqrt(maxOf(0.0f, radius * radius - (y + POOL_STEP / 2) * (y + POOL_STEP / 2)))
                val snapped = ceil(half / POOL_STEP) * POOL_STEP
                val left = maxOf(center.x - snapped, start.x + 1.0f)
                val right = minOf(center.x + snapped, start.x + size.x - 1.0f)
                val top = maxOf(center.y + y, start.y + 1.0f)
                val bottom = minOf(center.y + y + POOL_STEP, start.y + size.y - 1.0f)
                rect(left, top, right - left, bottom - top, GuiTheme.POOL)
                y += POOL_STEP
            }
        }
    }

    companion object {
        private const val MAX_BANDS = 24
        private const val BAND_HEIGHT = 2.0f
        private const val LIGHT_STEP = 3.0f
        private const val LIGHT_REACH = 48.0f
        private const val LIGHT_ALPHA = 0.28f
        private const val GLINT_STEP = 3.0f
        private const val GLINT_WIDTH = 12.0f
        private const val POOL_STEP = 4.0f
        private val POOL_RINGS = floatArrayOf(64.0f, 44.0f, 24.0f)

        fun bands(height: Float) = ceil(height / BAND_HEIGHT).toInt().coerceIn(1, MAX_BANDS)

        fun falloff(distance: Float, reach: Float): Float {
            val near = (1.0f - abs(distance) / reach).coerceAtLeast(0.0f)
            return near * near
        }
    }
}
