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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Where things of the world are on the screen, for overlays that point at them. Those should be [UiView.animated]. */
object UiWorld {
    private const val NEAR = 0.05f

    /** The size of the screen, in the unit overlays are drawn with. */
    fun screenSize(session: PlaySession): Vec2f? = session.rendering?.context?.renderer?.get(GUIRenderer)?.scaledSize

    /** May be outside of the screen. Null when it is behind the camera or nothing is drawn yet. */
    fun project(session: PlaySession, x: Double, y: Double, z: Double): Vec2f? {
        val context = session.rendering?.context ?: return null
        val size = screenSize(session) ?: return null
        val offset = context.camera.offset.offset
        return project(context.camera.matrix.viewProjectionMatrix, (x - offset.x).toFloat(), (y - offset.y).toFloat(), (z - offset.z).toFloat(), size)
    }

    internal fun project(matrix: Mat4f, x: Float, y: Float, z: Float, size: Vec2f): Vec2f? {
        val clip = matrix * Vec4f(x, y, z, 1.0f)
        if (clip.w <= NEAR) return null
        return Vec2f((clip.x / clip.w + 1.0f) / 2.0f * size.x, (1.0f - clip.y / clip.w) / 2.0f * size.y)
    }
}
