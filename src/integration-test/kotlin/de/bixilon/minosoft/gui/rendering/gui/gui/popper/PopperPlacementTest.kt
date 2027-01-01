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
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["gui"])
class PopperPlacementTest {
    private val window = Vec2f(200.0f, 100.0f)
    private val size = Vec2f(50.0f, 20.0f)

    fun `right of the pointer`() = assertEquals(PopperPlacement.beside(Vec2f(20.0f, 50.0f), size, window), Vec2f(29.0f, 38.0f))

    fun `left of the pointer at the right edge`() = assertEquals(PopperPlacement.beside(Vec2f(180.0f, 50.0f), size, window), Vec2f(121.0f, 38.0f))

    fun `stays in the window`() {
        assertEquals(PopperPlacement.beside(Vec2f(20.0f, 2.0f), size, window), Vec2f(29.0f, 0.0f))
        assertEquals(PopperPlacement.beside(Vec2f(20.0f, 99.0f), size, window), Vec2f(29.0f, 80.0f))
        assertEquals(PopperPlacement.beside(Vec2f(20.0f, 50.0f), Vec2f(300.0f, 300.0f), window), Vec2f(0.0f, 0.0f))
    }

    fun above() {
        assertEquals(PopperPlacement.above(Vec2f(20.0f, 50.0f), size, window), Vec2f(20.0f, 30.0f))
        assertEquals(PopperPlacement.above(Vec2f(180.0f, 10.0f), size, window), Vec2f(150.0f, 0.0f))
    }
}
