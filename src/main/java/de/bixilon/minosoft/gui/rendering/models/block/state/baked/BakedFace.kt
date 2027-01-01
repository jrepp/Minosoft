/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.models.block.state.baked

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesher.SolidSectionMesher.Companion.SELF_LIGHT_INDEX
import de.bixilon.minosoft.gui.rendering.light.ao.AmbientOcclusionUtil
import de.bixilon.minosoft.gui.rendering.light.terrain.TerrainQuadLight
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelLighting
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.Shades.Companion.shade
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.tint.TintUtil
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray

class BakedFace(
    val positions: FaceVertexData,
    val uv: UnpackedUVArray,
    val shade: Shades,
    val tintIndex: Int,
    lightDirection: Directions?,
    val texture: Texture,
    val properties: FaceProperties? = null,
    val cullFace: Directions? = null,
    val ambientOcclusion: Boolean = true,
    private val materialColor: RGBColor = RGBColor(0xffffff),
    val lightFloor: ModelLighting = ModelLighting.DEFAULT,
) {
    val packedUV = uv.pack()
    private val lightIndex = lightDirection?.ordinal ?: SELF_LIGHT_INDEX


    constructor(
        positions: FaceVertexData,
        uv: UnpackedUVArray,
        shade: Boolean,
        tintIndex: Int,
        texture: Texture,
        direction: Directions,
        properties: FaceProperties?,
        cullFace: Directions? = null,
        ambientOcclusion: Boolean = true,
        materialColor: RGBColor = RGBColor(0xffffff),
        lightFloor: ModelLighting = ModelLighting.DEFAULT,
    ) : this(
        positions,
        uv,
        if (shade) direction.shade else Shades.NONE,
        tintIndex,
        if (properties == null) null else direction,
        texture,
        properties,
        cullFace,
        ambientOcclusion,
        materialColor,
        lightFloor,
    )

    private fun color(tint: RGBColor): RGBColor {
        val shaded=TintUtil.calculateTint(tint,shade)
        if(materialColor.rgb==0xffffff) return shaded
        return RGBColor(shaded.red*materialColor.red/255,shaded.green*materialColor.green/255,shaded.blue*materialColor.blue/255)
    }

    fun baseTint(tints: RGBArray?): RGBColor = tints.getOrWhite(tintIndex)

    fun light(light: ByteArray?): Int = lightFloor.apply(light?.get(lightIndex)?.toInt()?.and(0xFF) ?: LightLevel.MAX_LEVEL)

    fun render(offset: Vec3f, consumer: BlockVertexConsumer, tints: RGBArray?, light: ByteArray?, ao: IntArray?) {
        val tint = color(tints.getOrWhite(tintIndex))
        val light = light(light)

        consumer.addQuad(offset, this.positions, packedUV, texture, light, tint, ao ?: AmbientOcclusionUtil.EMPTY)
    }

    fun render(
        offset: Vec3f,
        consumer: BlockVertexConsumer,
        tints: RGBArray?,
        smooth: TerrainQuadLight,
        vertexTints: Array<RGBColor>?,
        ground: Int = 0,
    ) {
        val fallback = baseTint(tints)
        val colors = IntArray(4) {
            val base = color(vertexTints?.get(it) ?: fallback) * smooth.brightness[it]
            if (ground == 0) base.rgb else GroundBounce.apply(base, RGBColor(ground), positions[it * 3 + 1]).rgb
        }
        val light = if(lightFloor.hasMinimum) IntArray(4) { lightFloor.apply(smooth.light[it]) } else smooth.light
        consumer.addQuad(offset, positions, packedUV, texture, light, colors, smooth.flipDiagonal)
    }


    fun RGBArray?.getOrWhite(index: Int): RGBColor {
        if (this == null) return RGBColor(0xffffff)
        return if (index >= 0 && index < size) get(index) else RGBColor(0xffffff)
    }
}
