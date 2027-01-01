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
import de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

@Test(groups = ["gui"])
class ThemePainterTest {
    private class Recorder : DummyGuiVertexConsumer() {
        val quads = mutableListOf<Pair<Vec2f, Vec2f>>()

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Pair(start, end)
        }
    }

    private val start = Vec2f(10.0f, 20.0f)
    private val size = Vec2f(50.0f, 17.0f)

    private fun assertInside(recorder: Recorder) {
        assertTrue(recorder.quads.isNotEmpty())
        for ((from, to) in recorder.quads) {
            assertTrue(from.x >= start.x && from.y >= start.y && to.x <= start.x + size.x + 0.001f && to.y <= start.y + size.y + 0.001f, "$from to $to leaves the box")
        }
    }

    fun `box leaves its corners open`() {
        val recorder = Recorder()
        ThemePainter(recorder, null).box(start, size, GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, GuiTheme.BORDER, 2.0f)
        assertInside(recorder)
        assertTrue(recorder.quads.none { (from, _) -> from.x < start.x + 1.0f && from.y < start.y + 1.0f })
    }

    fun `glint never leaves the box`() {
        val time = TestTimeSource()
        val light = HoverLight(time)
        light.enter(0.0f)
        val recorder = Recorder()
        repeat(45) {
            time += 10.milliseconds
            light.advance()
            ThemePainter(recorder, null).light(start, size, light, GuiTheme.ACCENT)
        }
        assertInside(recorder)
    }

    fun `pool of light is cut at the panel`() {
        val recorder = Recorder()
        ThemePainter(recorder, null).pool(start, size, start)
        assertInside(recorder)
    }

    fun `slot frames the item with one pixel`() {
        val recorder = Recorder()
        ThemePainter(recorder, null).slot(Vec2f(8.0f, 84.0f), Vec2f(17.0f))
        assertEquals(recorder.quads.minOf { it.first.x }, 7.0f)
        assertEquals(recorder.quads.minOf { it.first.y }, 83.0f)
        assertEquals(recorder.quads.maxOf { it.second.x }, 25.0f)
        assertEquals(recorder.quads.maxOf { it.second.y }, 101.0f)
    }

    fun `gradient has a bounded number of bands`() {
        assertEquals(ThemePainter.bands(0.0f), 1)
        assertEquals(ThemePainter.bands(15.0f), 8)
        assertEquals(ThemePainter.bands(1000.0f), 24)
    }
}
