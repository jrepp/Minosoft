/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.data.Axes
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.shapes.aabb.AABB
import de.bixilon.minosoft.data.registries.shapes.aabb.AABBList
import kotlin.test.*

class MekanismCableShapesTest {
    @Test fun `all six source directions reach cell boundary only when connected`() {
        for (side in 0..5) for (mode in 0..3) {
            val modes=IntArray(6) { 3 };modes[side]=mode
            val snapshot=MekanismCableShapes.snapshot(modes)
            val normal=Directions.VALUES[side].vectord
            val hit=requireNotNull(snapshot.outline.raycast(Vec3d(.5)+normal*1.5,-normal))
            assertEquals(if (mode==3) 1.3125 else 1.0,hit.distance)
            assertSame(snapshot.collision,snapshot.outline)
            val boxes=(snapshot.collision as? AABBList)?.aabbs?.toList() ?: listOf(snapshot.collision as AABB)
            assertEquals(listOf(2,4,4,1)[mode],boxes.size)
            assertTrue(boxes.all { box -> Axes.VALUES.all { box.min[it]>=0.0 && box.max[it]<=1.0 } })
        }
    }
    @Test fun `push and pull use their exact stepped connector widths`() {
        fun ray(mode: Int,x: Double): Double? {
            val modes=IntArray(6) { 3 };modes[2]=mode
            return MekanismCableShapes.snapshot(modes).outline.raycast(Vec3d(x,.5,-1.0),Vec3d(0.0,0.0,1.0))?.distance
        }
        assertNull(ray(0,.3));assertNull(ray(1,.3));assertEquals(1.0,ray(2,.3));assertNull(ray(3,.3))
        assertEquals(1.0,ray(0,.4));assertEquals(1.0625,ray(1,.4));assertEquals(1.0,ray(2,.4));assertEquals(1.3125,ray(3,.4))
    }
    @Test fun `empty cell corners stay traversable and center contact stops at sixteenth bounds`() {
        val shape=MekanismCableShapes.snapshot(IntArray(6) { 3 }).collision
        assertFalse(shape.intersects(AABB(0.0,0.0,0.0,.2,.2,.2)))
        assertTrue(shape.intersects(AABB(.4,.4,.4,.6,.6,.6)))
        assertEquals(-.0625,shape.calculateMaxDistance(AABB(.4,.75,.4,.6,1.0,.6),Vec3d(0.0),-.5,Axes.Y))
        for (modes in listOf(IntArray(5),IntArray(7),intArrayOf(0,0,0,0,0,-1),intArrayOf(0,0,0,0,0,4))) {
            assertFailsWith<IllegalArgumentException> { MekanismCableShapes.snapshot(modes) }
        }
    }
}
