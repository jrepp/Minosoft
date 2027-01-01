/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.gui.gui.elements.input

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.inventory.CreativeItemCatalogElement
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

class TextInputSizingIntegrationTest {
    @Test
    fun `explicit preferred field remains clickable when empty or cleared`() {
        val gui = GuiRenderTestUtil.create(Vec2f(482.0f, 279.5f))
        val input = TextInputElement(gui, maxLength = 128)
        input.prefMaxSize = Vec2f(160.0f, 14.0f)
        input.prefSize = Vec2f(160.0f, 14.0f)
        input.forceApply()
        assertEquals(input.size, Vec2f(160.0f, 14.0f))
        input.onCharPress('x'.code)
        input.value = ""
        assertEquals(input.size, Vec2f(160.0f, 14.0f))
        assertEquals(input.value, "")
    }

    @Test
    fun `creative search keeps what is typed`() {
        val gui = GuiRenderTestUtil.create(Vec2f(482.0f, 279.5f))
        val search = CreativeItemCatalogElement.CatalogSearchElement(gui, Vec2f(158.0f, CreativeItemCatalogElement.SEARCH_HEIGHT)) {}
        for (char in "iron") search.onCharPress(char.code)
        assertEquals(search.value, "iron")
    }

    @Test
    fun `explicit field background follows the parent limit while default text remains automatic`() {
        val gui = GuiRenderTestUtil.create(Vec2f(80.0f, 20.0f))
        val parent = de.bixilon.minosoft.gui.rendering.gui.elements.primitive.ColorElement(gui, Vec2f(80.0f, 20.0f)).apply {
            prefMaxSize = Vec2f(80.0f, 20.0f)
        }
        val input = TextInputElement(gui, maxLength = 128, parent = parent)
        input.prefMaxSize = Vec2f(160.0f, 14.0f)
        input.prefSize = Vec2f(160.0f, 14.0f)
        input.forceApply()
        assertEquals(input.size, Vec2f(80.0f, 14.0f))
        input.render(Vec2f.EMPTY, input.cache, null)
        assertEquals(input.cache.data[0], -1.0f)
        assertEquals(input.cache.data[6], 1.0f)
        val automatic = TextInputElement(gui, value = "x", maxLength = 128)
        assertTrue(automatic.size.x > 0.0f && automatic.size.x < input.size.x)
    }
}
