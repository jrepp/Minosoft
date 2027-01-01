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

package de.bixilon.minosoft.gui.rendering.gui.gui.popper

import de.bixilon.kmath.vec.vec2.f.Vec2f

/** Where a popup goes, so that it stays in the window and does not cover what it belongs to. */
object PopperPlacement {
    private const val GAP = 9.0f
    private const val RISE = 12.0f

    /** Right of the pointer, or left of it when there is no space. */
    fun beside(pointer: Vec2f, size: Vec2f, window: Vec2f): Vec2f {
        var x = pointer.x + GAP
        if (x + size.x > window.x) x = pointer.x - GAP - size.x
        return Vec2f(x.coerceIn(0.0f, maxOf(0.0f, window.x - size.x)), (pointer.y - RISE).coerceIn(0.0f, maxOf(0.0f, window.y - size.y)))
    }

    /** On top of [position] and starting there. */
    fun above(position: Vec2f, size: Vec2f, window: Vec2f): Vec2f {
        return Vec2f(position.x.coerceIn(0.0f, maxOf(0.0f, window.x - size.x)), maxOf(0.0f, position.y - size.y))
    }
}
