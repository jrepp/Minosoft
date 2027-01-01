/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk.entities.renderer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.Axes
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.light.ao.AmbientOcclusionUtil
import de.bixilon.minosoft.gui.rendering.models.util.CuboidUtil
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray

/** Bounded local fluid geometry and material, independent of any external mod format. */
data class ContainedFluidVolume(
    val from: Vec3f,
    val to: Vec3f,
    val texture: ResourceLocation,
    val tint: RGBAColor,
    val top: Boolean = true,
    val flowing: Boolean = false,
    val emission: Int = 0,
) {
    init {
        for (axis in Axes.VALUES) require(from[axis].isFinite() && to[axis].isFinite() && from[axis] >= 0f && to[axis] <= 1f && from[axis] < to[axis])
        require(emission in 0..15)
    }

    fun render(consumer: BlockVertexConsumer, loaded: Texture) {
        for (side in Directions.VALUES) {
            if (side == Directions.DOWN || (side == Directions.UP && !top)) continue
            val positions = CuboidUtil.positions(side, from, to)
            val uv = FloatArray(8)
            for (vertex in 0..3) {
                val x = positions[vertex * 3]; val y = positions[vertex * 3 + 1]; val z = positions[vertex * 3 + 2]
                val u = when (side) {
                    Directions.NORTH, Directions.UP -> x
                    Directions.SOUTH -> from.x + to.x - x
                    Directions.EAST -> z
                    Directions.WEST -> from.z + to.z - z
                }
                val v = if (side == Directions.UP) 1f - z else 1f - y
                val scale = if (flowing) .5f else 1f
                val transformed = loaded.transformUV(Vec2f(u * scale, v * scale))
                uv[vertex * 2] = transformed.x; uv[vertex * 2 + 1] = transformed.y
            }
            consumer.addQuad(Vec3f.EMPTY, positions, UnpackedUVArray(uv).pack(), loaded, 0xff, tint, AmbientOcclusionUtil.EMPTY)
        }
    }
}
