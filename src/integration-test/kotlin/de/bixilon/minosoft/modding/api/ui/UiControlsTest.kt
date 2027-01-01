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

import de.bixilon.minosoft.config.key.KeyCodes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class UiControlsTest {
    private fun viewport() = UiViewport(0.5f, 2.0f).apply {
        place(10.0f, 20.0f, 100.0f, 50.0f)
        area(-200.0f, -100.0f, 200.0f, 100.0f)
    }

    fun `zooming keeps what is under the pointer`() {
        val view = viewport()
        val x = view.toAreaX(30.0f)
        val y = view.toAreaY(60.0f)
        view.zoom(30.0f, 60.0f, 1.5f)
        assertEquals(view.zoom, 1.5f)
        assertEquals(view.toAreaX(30.0f), x, 0.001f)
        assertEquals(view.toAreaY(60.0f), y, 0.001f)
        assertEquals(view.toScreenX(x), 30.0f, 0.001f)
        view.zoom(30.0f, 60.0f, 100.0f)
        assertEquals(view.zoom, 2.0f)
    }

    fun `dragging moves the area with the pointer, up to its edge`() {
        val view = viewport()
        assertFalse(view.grab(5.0f, 30.0f))
        assertTrue(view.grab(60.0f, 45.0f))
        view.drag(50.0f, 40.0f)
        assertEquals(view.centerX, 10.0f)
        assertEquals(view.centerY, 5.0f)
        view.drag(-5000.0f, 40.0f)
        assertEquals(view.centerX, 200.0f)
        view.drop()
        view.drag(60.0f, 45.0f)
        assertEquals(view.centerX, 200.0f)
    }

    fun `fit shows everything without enlarging`() {
        val view = viewport()
        view.area(0.0f, 0.0f, 150.0f, 50.0f)
        view.fit()
        assertEquals(view.zoom, 100.0f / 150.0f, 0.001f)
        assertEquals(view.toScreenX(0.0f), 10.0f, 0.001f)
        view.area(0.0f, 0.0f, 10.0f, 10.0f)
        view.fit()
        assertEquals(view.zoom, 1.0f)
    }

    fun `scroll area`() {
        val area = UiScrollArea().apply { place(0.0f, 10.0f, 50.0f, 100.0f) }
        area.content(80.0f)
        assertFalse(area.scrolls)
        assertFalse(area.grab(49.0f, 20.0f))
        area.content(400.0f)
        assertTrue(area.scrolls)
        area.reveal(150.0f, 160.0f)
        assertEquals(area.offset, 60.0f)
        assertEquals(area.toContentY(20.0f), 70.0f)
        area.reveal(50.0f, 60.0f)
        assertEquals(area.offset, 50.0f)
        area.scroll(-1000.0f)
        assertTrue(area.grab(49.0f, 15.0f))
        area.drag(1000.0f)
        assertEquals(area.offset, 300.0f)
        area.content(150.0f)
        assertEquals(area.offset, 50.0f)
    }

    private val measure = { text: String -> text.length * 6.0f }

    fun `typing and deleting`() {
        val changes = mutableListOf<String>()
        val field = UiTextField("ab", maxLength = 4) { changes += it }
        field.character('x'.code)
        assertEquals(field.value, "ab", "only with focus")
        field.focused = true
        field.key(KeyCodes.KEY_LEFT)
        field.character('x'.code)
        assertEquals(field.value, "axb")
        field.key(KeyCodes.KEY_BACKSPACE)
        field.key(KeyCodes.KEY_DELETE)
        assertEquals(field.value, "a")
        field.key(KeyCodes.KEY_DELETE)
        field.insert("bcdef")
        assertEquals(field.value, "abcd")
        assertFalse(field.key(KeyCodes.KEY_ENTER))
        assertEquals(changes, listOf("axb", "ab", "a", "abcd"))
    }

    fun `a character of two halves stays whole`() {
        val field = UiTextField("a\uD83D\uDE00").apply { focused = true }
        field.key(KeyCodes.KEY_BACKSPACE)
        assertEquals(field.value, "a")
    }

    fun `long text follows the cursor`() {
        val field = UiTextField("abcdefghij").apply { focused = true }
        assertEquals(field.scrollTo(30.0f, measure), 5)
        field.click(13.0f, measure)
        assertEquals(field.cursor, 7)
        field.key(KeyCodes.KEY_HOME)
        assertEquals(field.scrollTo(30.0f, measure), 0)
    }
}
