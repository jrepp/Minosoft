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

package de.bixilon.minosoft.gui.rendering.gui.elements.scroll

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class ClippedScrollPanelElementTest {

    fun `a row that changes redraws the panel`() {
        val gui = GuiRenderTestUtil.create()
        val row = ColorElement(gui, Vec2f(10.0f, 10.0f), ChatColors.WHITE)
        val panel = ClippedScrollPanelElement(gui, Vec2f(50.0f, 50.0f), listOf(row))
        repeat(2) {
            panel.render(Vec2f.EMPTY, panel.cache, null)
            panel.cacheUpToDate = true // what drawing it into something else does
            assertTrue(row.cacheUpToDate)
            row.cacheUpToDate = false
            assertFalse(panel.cacheUpToDate)
        }
    }
}
