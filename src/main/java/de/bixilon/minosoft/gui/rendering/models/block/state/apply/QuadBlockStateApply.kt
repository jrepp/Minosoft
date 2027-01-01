/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.Axes
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedFace
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedModel
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray

/** Normalized quad geometry preserves individual UV corners and uses the ordinary terrain/item pipeline. */
class QuadBlockStateApply(quads: List<Quad>, display: Map<DisplayPositions, ModelDisplay>? = null, private val particle: ResourceLocation? = null) : BlockStateApply {
    class Quad(positions: List<Vec3f>, uv: List<Vec2f>, val direction: Directions, val texture: ResourceLocation) {
        init {
            require(positions.size == 4 && uv.size == 4)
            require(positions.all { p -> Axes.VALUES.all { p[it].isFinite() && p[it] in -16f..16f } })
            require(uv.all { it.x.isFinite() && it.y.isFinite() && it.x in -16f..16f && it.y in -16f..16f })
        }
        val positions = java.util.List.copyOf(positions.map { Vec3f(it.x,it.y,it.z) })
        val uv = java.util.List.copyOf(uv.map { Vec2f(it.x,it.y) })
    }
    init { require(quads.size <= 4096); require(display == null || display.size <= 16) }
    private val quads = quads.toList()
    private val display = display?.toMap()
    private var prepared: Map<ResourceLocation, Texture>? = null
    private var baked: BakedModel? = null

    override fun load(textures: TextureManager) {
        check(prepared == null) { "Quad geometry is already prepared." }
        prepared = (quads.map { it.texture } + listOfNotNull(particle)).distinct().associateWith { textures.static.create(it.texture()) }
    }
    override fun bake(): BakedModel {
        baked?.let { return it }
        val textures = checkNotNull(prepared) { "Quad geometry has not been prepared." }
        val faces = Array(Directions.SIZE) { mutableListOf<BakedFace>() }
        for (quad in quads) {
            val texture = textures.getValue(quad.texture)
            val positions = quad.positions.flatMap { listOf(it.x,it.y,it.z) }.toFloatArray()
            val uv = quad.uv.flatMap { texture.transformUV(it).let { p -> listOf(p.x,p.y) } }.toFloatArray()
            faces[quad.direction.ordinal] += BakedFace(positions, UnpackedUVArray(uv), true, -1, texture, quad.direction, null)
        }
        return BakedModel(Array(Directions.SIZE) { faces[it].toTypedArray() }, arrayOfNulls(Directions.SIZE), display,
            (particle ?: quads.firstOrNull()?.texture)?.let { textures.getValue(it) }).also { baked = it }
    }
}
