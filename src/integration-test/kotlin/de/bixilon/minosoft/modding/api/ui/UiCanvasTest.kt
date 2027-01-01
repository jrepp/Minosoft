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
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.VerticalAlignments
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.PI

@Test(groups = ["gui"])
class UiCanvasTest {
    /** Records the corners of every quad, clockwise from the top left. */
    private class Recorder : GuiVertexConsumer {
        val quads = mutableListOf<List<Float>>()

        override fun ensureSize(primitives: Int) = Unit

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += listOf(start.x, start.y, end.x, start.y, end.x, end.y, start.x, end.y)
        }

        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += positions.toList()
        }

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += listOf(startX, startY, endX, startY, endX, endY, startX, endY)
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, italic: Boolean, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    private fun draw(action: (UiCanvas) -> Unit): List<List<Float>> {
        val recorder = Recorder()
        action(UiCanvas(GuiRenderTestUtil.create(), recorder, null))
        return recorder.quads
    }

    private fun assertQuad(actual: List<Float>, vararg expected: Float) {
        assertEquals(actual.size, expected.size)
        for (index in expected.indices) assertEquals(actual[index], expected[index], 0.001f, "corner value $index of $actual")
    }

    fun `nested transforms apply from the inside out`() {
        val quads = draw { canvas ->
            canvas.translate(10.0f, 20.0f) { moved -> moved.scale(2.0f) { it.fill(1.0f, 1.0f, 3.0f, 4.0f, ChatColors.WHITE) } }
            canvas.fill(0.0f, 0.0f, 1.0f, 1.0f, ChatColors.WHITE)
        }
        assertEquals(quads.size, 2)
        assertQuad(quads[0], 12.0f, 22.0f, 18.0f, 22.0f, 18.0f, 30.0f, 12.0f, 30.0f)
        assertQuad(quads[1], 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f)
    }

    fun `rotation turns clockwise on screen`() {
        val quads = draw { canvas -> canvas.rotate((PI / 2).toFloat()) { it.fill(0.0f, 0.0f, 4.0f, 2.0f, ChatColors.WHITE) } }
        assertQuad(quads.single(), 0.0f, 0.0f, 0.0f, 4.0f, -2.0f, 4.0f, -2.0f, 0.0f)
    }

    fun `line is centred on its ends`() {
        val quads = draw { it.line(5.0f, 0.0f, 5.0f, 10.0f, ChatColors.WHITE, width = 2.0f) }
        assertQuad(quads.single(), 6.0f, 0.0f, 6.0f, 10.0f, 4.0f, 10.0f, 4.0f, 0.0f)
        assertTrue(draw { it.line(1.0f, 1.0f, 1.0f, 1.0f, ChatColors.WHITE) }.isEmpty())
    }

    fun `clip follows the transform around it`() {
        val quads = draw { canvas ->
            canvas.translate(100.0f, 0.0f) { moved -> moved.clip(0.0f, 0.0f, 10.0f, 10.0f) { it.fill(5.0f, 5.0f, 20.0f, 20.0f, ChatColors.WHITE) } }
        }
        assertQuad(quads.single(), 105.0f, 5.0f, 110.0f, 5.0f, 110.0f, 10.0f, 105.0f, 10.0f)
    }

    fun `panels and buttons stay inside their place`() {
        for (quads in listOf(draw { it.panel(3.0f, 4.0f, 50.0f, 20.0f) }, draw { it.button(3.0f, 4.0f, 50.0f, 20.0f, hovered = true) })) {
            assertTrue(quads.isNotEmpty())
            for (quad in quads) assertTrue(quad[0] >= 3.0f && quad[1] >= 4.0f && quad[4] <= 53.001f && quad[5] <= 24.001f, "$quad")
        }
        assertTrue(draw { it.panel(0.0f, 0.0f, 2.0f, 10.0f) }.isEmpty())
    }

    fun `outline stays inside and does not overlap`() {
        val area = draw { it.outline(0.0f, 0.0f, 10.0f, 8.0f, ChatColors.WHITE) }.sumOf { ((it[2] - it[0]) * (it[5] - it[1])).toDouble() }
        assertEquals(area, 32.0, 0.001)
    }

    fun `placement keeps the margin from each edge`() {
        val screen = Vec2f(200.0f, 100.0f)
        val size = Vec2f(20.0f, 10.0f)
        fun place(horizontal: HorizontalAlignments, vertical: VerticalAlignments) =
            UiViewElement.place(screen, size, UiPlacement(horizontal, vertical, Vec2f(4.0f, 3.0f)))
        assertEquals(place(HorizontalAlignments.LEFT, VerticalAlignments.TOP), Vec2f(4.0f, 3.0f))
        assertEquals(place(HorizontalAlignments.CENTER, VerticalAlignments.CENTER), Vec2f(94.0f, 48.0f))
        assertEquals(place(HorizontalAlignments.RIGHT, VerticalAlignments.BOTTOM), Vec2f(176.0f, 87.0f))
    }

    fun `a view that throws is switched off`() {
        var draws = 0
        val view = object : UiView {
            override val size = Vec2f(10.0f, 10.0f)
            override fun update() = true
            override fun draw(canvas: UiCanvas) {
                draws++
                error("broken mod")
            }
        }
        val placement = UiPlacement(HorizontalAlignments.LEFT, VerticalAlignments.TOP)
        val element = UiViewElement(GuiRenderTestUtil.create(), "test", ResourceLocation.of("test:broken"), view, placement)
        assertFalse(element.skip)
        element.forceRender(Vec2f.EMPTY, Recorder(), null)
        element.tick()
        element.forceRender(Vec2f.EMPTY, Recorder(), null)
        assertTrue(element.skip)
        assertEquals(draws, 1)
    }
}
