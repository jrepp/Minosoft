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

package de.bixilon.minosoft.gui.rendering.skeletal.model.elements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import de.bixilon.minosoft.gui.rendering.models.block.element.face.FaceUV
import de.bixilon.minosoft.gui.rendering.models.util.CuboidUtil
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalBakeContext
import de.bixilon.minosoft.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import de.bixilon.minosoft.gui.rendering.skeletal.instance.rotateSkeletalExact
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoFaceNormalSource

data class SkeletalFace(
    val uv: FaceUV? = null,
    val texture: ResourceLocation? = null,
    val rotation: Int = 0,
    val normal: Vec3f? = null,
) {


    fun bake(context: SkeletalBakeContext, direction: Directions, element: SkeletalElement, transform: Int, path: String) {
        val material = texture ?: context.texture ?: throw IllegalStateException("Element has no texture set!")
        if (material in context.excludedMaterials || context.includedMaterials?.let { material !in it } == true) return
        val from = context.offset + (element.from - context.inflate) / BLOCK_SIZE
        val to = context.offset + (element.to + context.inflate) / BLOCK_SIZE
        val positions = CuboidUtil.positions(direction, from, to)
        val localPositions = if (context.geckoNormalSources) (0 until 4).map { i ->
            Vec3f(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2])
        } else emptyList()

        val texture = context.textures[material] ?: throw IllegalStateException("Texture not found!")

        val uv = this.uv ?: element.boxUvSize?.let {
            CuboidUtil.cubeUV(element.uv!!, it, direction)
        } ?: CuboidUtil.cubeUV(element.uv!!, element.from, element.to, direction)

        val uvData = FaceUV(
            texture.texture.transformUV(Vec2f(uv.start.x, uv.end.y) / texture.properties.resolution),
            texture.texture.transformUV(Vec2f(uv.end.x, uv.start.y) / texture.properties.resolution),
        ).toArray(direction, rotation)


        val normal = MVec3f(this.normal ?: direction.vectorf)

        if (context.rotation != null) {
            val origin = context.rotation.origin?.div(BLOCK_SIZE) ?: ((to + from) / 2.0f)

            val rad = -context.rotation.value.rad

            normal.rotateSkeletalExact(rad)
            normal.normalizeAssign()

            val vec = MVec3f()

            for (i in 0 until 4) {
                vec.read(positions, i * Vec3f.LENGTH)
                vec -= origin
                vec.rotateSkeletalExact(rad)
                vec += origin
                vec.write(positions, i * Vec3f.LENGTH)
            }
        }


        // Gecko's emitted vertex order selects the other diagonal on these faces.
        val flipDiagonal = element.geckoFaceDiagonals && when (direction) {
            Directions.UP, Directions.NORTH, Directions.EAST -> true
            else -> false
        }
        if (context.geckoNormalSources) {
            val angles = context.rotation?.value?.rad?.let { -it } ?: Vec3f.EMPTY
            val original = this.normal ?: direction.vectorf
            val pivot = context.rotation?.let { it.origin?.div(BLOCK_SIZE) ?: ((to + from) / 2.0f) }
            val source = GeckoFaceNormalSource(Vec3f(angles.x, -angles.y, angles.z), Vec3f(-original.x, original.y, -original.z), localPositions, pivot)
            context.consumer.addGeckoQuad(positions, uvData, transform, normal.unsafe, texture.texture, path, element.flatNormalMask, flipDiagonal, source)
        } else {
            context.consumer.addQuadWithNormalMaskAndDiagonal(positions, uvData, transform, normal.unsafe, texture.texture, path, element.flatNormalMask, flipDiagonal)
        }
    }

    companion object {
        val DEFAULT = SkeletalFace()
    }
}
