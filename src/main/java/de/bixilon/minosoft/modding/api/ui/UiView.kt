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
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.VerticalAlignments

/**
 * Something a mod draws. The host calls it from one thread at a time, but not always the same one, so data that
 * arrives from the server must be handed over safely.
 */
interface UiView {
    val size: Vec2f

    /** Draws every frame instead of only when [update] asks for it, for example to follow the camera. */
    val animated: Boolean get() = false

    /** Called every tick. Returns true when the view has to be drawn again. */
    fun update(): Boolean

    fun draw(canvas: UiCanvas)
}

/** Where an overlay sits on the screen, and how far from that edge. */
data class UiPlacement(
    val horizontal: HorizontalAlignments,
    val vertical: VerticalAlignments,
    val margin: Vec2f = Vec2f.EMPTY,
)
