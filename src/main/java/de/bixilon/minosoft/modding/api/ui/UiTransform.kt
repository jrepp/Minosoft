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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Maps a view's own coordinates to those of the surface around it. */
data class UiTransform(
    val xx: Float = 1.0f,
    val yx: Float = 0.0f,
    val xy: Float = 0.0f,
    val yy: Float = 1.0f,
    val x: Float = 0.0f,
    val y: Float = 0.0f,
) {
    init {
        require(xx.isFinite() && yx.isFinite() && xy.isFinite() && yy.isFinite() && x.isFinite() && y.isFinite()) { "A UI transform must be finite." }
    }

    /** Rectangles stay upright rectangles, so the cheaper paths for quads and characters apply. */
    val upright: Boolean get() = abs(yx) < EPSILON && abs(xy) < EPSILON && xx > 0.0f && yy > 0.0f

    fun apply(px: Float, py: Float) = Vec2f(xx * px + xy * py + x, yx * px + yy * py + y)

    companion object {
        private const val EPSILON = 1.0E-5f

        fun translate(x: Float, y: Float) = UiTransform(x = x, y = y)
        fun scale(x: Float, y: Float = x) = UiTransform(xx = x, yy = y)

        /** Clockwise on screen, in radians. */
        fun rotate(angle: Float): UiTransform {
            val sin = sin(angle)
            val cos = cos(angle)
            return UiTransform(xx = cos, yx = sin, xy = -sin, yy = cos)
        }
    }
}
