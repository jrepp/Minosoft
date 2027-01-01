/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.test.*

class QuadBlockStateApplyTest {
    private val texture=ResourceLocation.of("test:quad")
    @Test fun `quad freezes caller coordinates and preserves independent UV corners`() {
        val position=MVec3f(0f,0f,0f);val uv=MVec2f(.25f,.75f)
        val positions=mutableListOf(position.unsafe,Vec3f(1f,0f,0f),Vec3f(1f,1f,0f),Vec3f(0f,1f,0f))
        val coords=listOf(uv.unsafe,Vec2f(1f,.5f),Vec2f(.75f,.75f),Vec2f(.25f,.75f))
        val quad=QuadBlockStateApply.Quad(positions,coords,Directions.NORTH,texture)
        position.x=5f;uv.x=1f;positions.clear()
        assertEquals(quad.positions[0],Vec3f(0f,0f,0f));assertEquals(quad.uv[0],Vec2f(.25f,.75f))
        assertEquals(quad.positions.size,4)
        assertFailsWith<UnsupportedOperationException> { (quad.positions as MutableList).clear() }
        assertFailsWith<UnsupportedOperationException> { (quad.uv as MutableList).clear() }
    }
    @Test fun `invalid geometry fails before texture preparation`() {
        val positions=List(4) { Vec3f(0f) };val uv=List(4) { Vec2f(0f) }
        assertFailsWith<IllegalArgumentException> { QuadBlockStateApply.Quad(positions.take(3),uv,Directions.UP,texture) }
        assertFailsWith<IllegalArgumentException> { QuadBlockStateApply.Quad(positions,List(4) { Vec2f(Float.NaN) },Directions.UP,texture) }
        assertFailsWith<IllegalArgumentException> { QuadBlockStateApply.Quad(List(4) { Vec3f(Float.POSITIVE_INFINITY) },uv,Directions.UP,texture) }
        val quad=QuadBlockStateApply.Quad(positions,uv,Directions.UP,texture)
        assertFailsWith<IllegalArgumentException> { QuadBlockStateApply(List(4097) { quad }) }
        assertFailsWith<IllegalStateException> { QuadBlockStateApply(listOf(quad)).bake() }
    }
}
