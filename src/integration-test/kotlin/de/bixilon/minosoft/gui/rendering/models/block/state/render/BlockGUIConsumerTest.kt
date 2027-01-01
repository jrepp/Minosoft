/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.render

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Broken
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.light.ao.AmbientOcclusionUtil
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.models.util.CuboidUtil
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTexture
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureLoader
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import de.bixilon.minosoft.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.abs

@Test(groups = ["models"])
class BlockGUIConsumerTest {

    private fun create(display: ModelDisplay = ModelDisplay.DEFAULT): BlockGUIConsumer {
        val gui = GUIRenderer::class.java.allocate()
        val consumer = GuiConsumer()

        return BlockGUIConsumer(gui, Vec2f(11, 12), consumer, null, display, Vec2f(45))
    }

    private fun BlockGUIConsumer.assertVertices(expected: Array<Vec2f>) {
        val consumer = this.consumer.unsafeCast<GuiConsumer>()

        if (consumer.vertices.size != expected.size) throw AssertionError("Size mismatch")

        for (index in expected.indices) {
            val delta = expected[index] - consumer.vertices[index]
            if (delta.length2() < 0.01f) continue
            throw AssertionError("Vertex at index $index mismatched: Expected ${expected[index]}, but got ${consumer.vertices[index]}")
        }
    }


    @Test
    fun `thin button geometry is centered and contained`() {
        val consumer = create()
        val uv = UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)).pack()
        for (direction in Directions.VALUES) {
            val position = CuboidUtil.positions(direction, Vec3f(0.375f, 0.0f, 0.375f), Vec3f(0.625f, 0.125f, 0.625f))
            consumer.addQuad(Vec3f.EMPTY, position, uv, DummyTexture(), 0, ChatColors.WHITE.rgb(), AmbientOcclusionUtil.EMPTY)
        }
        consumer.flush()

        val vertices = consumer.consumer.unsafeCast<GuiConsumer>().vertices
        assertEquals(vertices.size, Directions.VALUES.size * 4)
        val minX = vertices.minOf { it.x }
        val minY = vertices.minOf { it.y }
        val maxX = vertices.maxOf { it.x }
        val maxY = vertices.maxOf { it.y }

        assertTrue(minX >= 11.0f && maxX <= 56.0f)
        assertTrue(minY >= 12.0f && maxY <= 57.0f)
        assertTrue(abs((minX + maxX) / 2.0f - 33.5f) < 0.01f)
        assertTrue(abs((minY + maxY) / 2.0f - 34.5f) < 0.01f)
    }

    @Test
    fun `near faces of a block cover the far ones`() {
        val uv = UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)).pack()
        val near = setOf(Directions.UP, Directions.NORTH, Directions.EAST)
        // Every order of adding the faces must give the same picture.
        for (order in listOf(Directions.VALUES.toList(), Directions.VALUES.reversed())) {
            val consumer = create(ModelDisplay(rotation = Vec3f(30.0f, 225.0f, 0.0f).rad, scale = Vec3f(0.625f)))
            val textures = order.associateWith { DummyTexture() }
            for (direction in order) {
                consumer.addQuad(Vec3f.EMPTY, CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f.ONE), uv, textures.getValue(direction), 0, ChatColors.WHITE.rgb(), AmbientOcclusionUtil.EMPTY)
            }
            consumer.flush()
            val drawn = consumer.consumer.unsafeCast<GuiConsumer>()
            val last = drawn.textures.takeLast(3).map { texture -> order.single { textures[it] === texture } }.toSet()
            assertEquals(last, near)

            fun height(direction: Directions): Float {
                val index = drawn.textures.indexOfFirst { it === textures[direction] }
                return drawn.vertices.subList(index * 4, index * 4 + 4).map { it.y }.average().toFloat()
            }
            assertTrue(height(Directions.UP) < height(Directions.NORTH), "the top is above the sides")
        }
    }

    private class GuiConsumer : GuiVertexConsumer {
        val textures: MutableList<ShaderTexture> = mutableListOf()
        val vertices: MutableList<Vec2f> = mutableListOf()

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = Broken()

        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Broken()

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, italic: Boolean, tint: RGBAColor, options: GUIVertexOptions?) = Broken()
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
            textures += texture
            for (index in 0 until PrimitiveTypes.QUAD.vertices) {
                vertices += Vec2f(positions[index * Vec2f.LENGTH], positions[index * Vec2f.LENGTH + 1])
            }
        }
    }
}
