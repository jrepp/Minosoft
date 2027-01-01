/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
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

package de.bixilon.minosoft.gui.rendering.chunk.mesh

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.builder.VertexConsumer
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray

interface BlockVertexConsumer : VertexConsumer {

    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray)

    /** Optional material-alpha extension; legacy consumers must never silently discard opacity. */
    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray) {
        require(tint.alpha == 255) { "This vertex consumer does not support material alpha" }
        addQuad(offset, positions, uv, texture, light, tint.rgb(), ao)
    }

    fun addQuad(
        offset: Vec3f,
        positions: FaceVertexData,
        uv: PackedUVArray,
        texture: ShaderTexture,
        light: IntArray,
        tint: IntArray,
        flipDiagonal: Boolean,
    ) {
        addQuad(offset, positions, uv, texture, light[0], RGBColor(tint[0]), IntArray(4))
    }
}
