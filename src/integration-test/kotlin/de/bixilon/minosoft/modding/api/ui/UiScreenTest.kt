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
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseActions
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class UiScreenTest {
    private class Recording : UiScreen {
        val calls = mutableListOf<String>()
        var popup = false
        var broken = false
        override val capturesBack get() = popup
        override fun resize(width: Float, height: Float) { calls += "resize $width $height" }
        override fun open(host: UiHost) { calls += "open" }
        override fun close() { calls += "close" }
        override fun press(x: Float, y: Float, button: MouseButtons) { calls += "press $x $y $button" }
        override fun release(x: Float, y: Float, button: MouseButtons) { calls += "release $x $y $button" }
        override fun key(key: KeyCodes) { if (broken) error("broken mod"); calls += "key $key" }
        override fun back() { calls += "back"; popup = false }
        override fun draw(canvas: UiCanvas) = Unit
    }

    private val closed = mutableListOf<UiScreenElement>()
    private fun element(screen: UiScreen) = UiScreenElement(GuiRenderTestUtil.create(Vec2f(200.0f, 100.0f)), "test", screen) { closed += it }

    fun `gets its size before it opens`() {
        val screen = Recording()
        element(screen).onOpen()
        assertEquals(screen.calls, listOf("resize 200.0 100.0", "open"))
    }

    fun `input and redraw`() {
        val screen = Recording()
        val element = element(screen)
        element.cacheUpToDate = true
        element.onMouseAction(Vec2f(3.0f, 4.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertFalse(element.cacheUpToDate)
        element.onMouseAction(Vec2f(5.0f, 6.0f), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        element.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        element.onKey(KeyCodes.KEY_A, KeyChangeTypes.RELEASE)
        assertEquals(screen.calls, listOf("press 3.0 4.0 LEFT", "release 5.0 6.0 LEFT", "key KEY_A"))
    }

    fun `escape goes to a popup first`() {
        val screen = Recording()
        val element = element(screen)
        screen.popup = true
        element.tick()
        assertFalse(element.canPop)
        element.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        element.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE)
        assertEquals(screen.calls, listOf("back"))
        assertFalse(element.canPop, "the same key must not close the screen too")
        element.tick()
        assertTrue(element.canPop)
    }

    fun `a screen that throws is closed`() {
        closed.clear()
        val screen = Recording()
        val element = element(screen)
        screen.broken = true
        repeat(2) { element.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS) }
        assertTrue(element.failed)
        assertTrue(element.canPop)
        assertEquals(closed, listOf(element))
    }

    fun `images are known until the last one lets go`() {
        val image = ResourceLocation.of("test:textures/gui/shared.png")
        val first = UiImages.register(image)
        val second = UiImages.register(image)
        first.close()
        first.close()
        assertTrue(image in UiImages.registered())
        second.close()
        assertFalse(image in UiImages.registered())
    }
}
