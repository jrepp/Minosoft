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

package de.bixilon.minosoft.gui.rendering.skeletal.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.system.base.MeshUtil.buffer
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import de.bixilon.minosoft.gui.rendering.util.mesh.struct.MeshStruct
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray

class SkeletalMesh(context: RenderContext, estimate: Int = 12, private val geckoLocalPositions: Boolean = false) : AbstractSkeletalMeshBuilder(context, SkeletalMeshStruct, estimate) {
    private val normalSources = mutableListOf<GeckoMeshFaceNormalSource>()
    override val geckoFaceNormalSources: List<GeckoMeshFaceNormalSource> get() = normalSources
    private var emittedVertices = 0

    override fun addGeckoQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String, normalMask: Int, flipDiagonal: Boolean, source: GeckoFaceNormalSource) {
        normalSources += GeckoMeshFaceNormalSource(emittedVertices, transform, path, normalMask, source)
        if (geckoLocalPositions) {
            require(source.localPositions.size == 4) { "Gecko local-position mesh requires four source vertices per face" }
            val local = FloatArray(12)
            source.localPositions.forEachIndexed { index, point ->
                local[index * 3] = point.x; local[index * 3 + 1] = point.y; local[index * 3 + 2] = point.z
            }
            // Each 64-face draw batch uploads the corresponding cube matrices
            // into the existing skeletal transform buffer slots.
            addQuadWithNormalMaskAndDiagonal(local, uv, emittedVertices / 4 % SkeletalManager.MAX_TRANSFORMS, normal, texture, path, normalMask, flipDiagonal)
        } else {
            addQuadWithNormalMaskAndDiagonal(positions, uv, transform, normal, texture, path, normalMask, flipDiagonal)
        }
    }

    inline fun addVertex(
        x: Float,
        y: Float,
        z: Float,
        u: Float,
        v: Float,
        transformNormal: Float,
        texture: ShaderTexture,
        midUv: Vec2f,
        tangent: Vec4f,
        normal: Vec3f,
    ) {
        data.add(
            x, y, z,
            u, v,
            transformNormal,
            texture.shaderId.buffer(),
            midUv.x, midUv.y,
        )
        data.add(tangent.x, tangent.y, tangent.z, tangent.w)
        data.add(normal.x, normal.y, normal.z)
    }

    private fun addVertex(
        position: FaceVertexData,
        positionOffset: Int,
        uv: UnpackedUVArray,
        uvOffset: Int,
        transformNormal: Float,
        texture: ShaderTexture,
        midUv: Vec2f,
        tangent: Vec4f,
        normal: Vec3f,
    ) = addVertex(
        position[positionOffset + 0], position[positionOffset + 1], position[positionOffset + 2],
        uv.raw[uvOffset + 0], uv.raw[uvOffset + 1],
        transformNormal,
        texture,
        midUv,
        tangent,
        normal,
    )

    override fun addQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String) {
        addQuadWithNormalMask(positions, uv, transform, normal, texture, path, 0)
    }

    override fun addQuadWithNormalMask(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String, normalMask: Int) {
        addQuadWithNormalMaskAndDiagonal(positions, uv, transform, normal, texture, path, normalMask, false)
    }

    override fun addQuadWithNormalMaskAndDiagonal(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String, normalMask: Int, flipDiagonal: Boolean) {
        val transformNormal = SkeletalMeshUtil.packTransformNormal(transform, normal, normalMask).buffer()
        val midUv = SkeletalMeshUtil.faceUvMidpoint(uv)
        val tangent = SkeletalMeshUtil.faceTangent(positions, uv, normal)

        iterate {
            addVertex(
                positions,
                it * Vec3f.LENGTH,
                uv,
                it * Vec2f.LENGTH,
                transformNormal,
                texture,
                midUv,
                tangent,
                normal,
            )
        }
        addIndexQuad(flipDiagonal = flipDiagonal)
        emittedVertices += 4
    }


    data class SkeletalMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
        val transformNormal: Int,
        val texture: ShaderTexture,
        val midUv: Vec2f,
        val tangent: Vec4f,
        val normal: Vec3f,
    ) {
        companion object : MeshStruct(SkeletalMeshStruct::class)
    }

    companion object : SkeletalMeshBuilder {
        override fun buildMesh(context: RenderContext) = SkeletalMesh(context)
    }
}
