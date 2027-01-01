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
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.font.renderer.properties.FontProperties
import de.bixilon.minosoft.gui.rendering.font.renderer.properties.FormattingProperties
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.system.base.texture.TexturePart
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.PackedUV
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Moves everything drawn through it. Nesting consumers nests the transforms. */
internal class TransformedGuiVertexConsumer(
    private val delegate: GuiVertexConsumer,
    private val transform: UiTransform,
    private val white: TexturePart,
) : GuiVertexConsumer {

    override fun ensureSize(primitives: Int) = delegate.ensureSize(primitives)

    override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
        require(positions.size == VERTICES * 2) { "A GUI quad must contain four 2D positions." }
        val moved = FloatArray(positions.size)
        for (index in 0 until VERTICES) {
            val point = transform.apply(positions[index * 2], positions[index * 2 + 1])
            moved[index * 2] = point.x
            moved[index * 2 + 1] = point.y
        }
        delegate.addQuad(moved, uv, texture, tint, options)
    }

    override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        if (transform.upright) {
            val start = transform.apply(startX, startY)
            val end = transform.apply(endX, endY)
            delegate.addQuad(start.x, start.y, end.x, end.y, texture, uvStartX, uvStartY, uvEndX, uvEndY, tint, options)
            return
        }
        corners(
            floatArrayOf(startX, startY, endX, startY, endX, endY, startX, endY),
            Vec2f(texture.transformU(uvStartX), texture.transformV(uvStartY)),
            Vec2f(texture.transformU(uvEndX), texture.transformV(uvEndY)),
            texture, tint, options,
        )
    }

    override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
        if (transform.upright) {
            delegate.addQuad(transform.apply(start.x, start.y), transform.apply(end.x, end.y), tint, options)
            return
        }
        addQuad(start, end, white, tint, options)
    }

    override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, italic: Boolean, tint: RGBAColor, options: GUIVertexOptions?) {
        if (transform.upright) {
            delegate.addChar(transform.apply(start.x, start.y), transform.apply(end.x, end.y), texture, uvStart, uvEnd, italic, tint, options)
            return
        }
        val slant = if (italic) (end.y - start.y) / FontProperties.CHAR_BASE_HEIGHT * FormattingProperties.ITALIC_OFFSET else 0.0f
        corners(
            floatArrayOf(start.x + slant, start.y, end.x + slant, start.y, end.x, end.y, start.x, end.y),
            uvStart, uvEnd, texture, tint, options,
        )
    }

    private fun corners(positions: FloatArray, uvStart: Vec2f, uvEnd: Vec2f, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
        val uv = PackedUVArray()
        uv[0] = PackedUV(uvStart.x, uvStart.y)
        uv[1] = PackedUV(uvEnd.x, uvStart.y)
        uv[2] = PackedUV(uvEnd.x, uvEnd.y)
        uv[3] = PackedUV(uvStart.x, uvEnd.y)
        addQuad(positions, uv, texture, tint, options)
    }

    private companion object {
        const val VERTICES = 4
    }
}
