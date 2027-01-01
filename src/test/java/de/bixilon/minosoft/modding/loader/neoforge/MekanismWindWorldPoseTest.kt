/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class MekanismWindWorldPoseTest {
    @Test fun `world geometry preserves original body and rotor faces in source bounding volume`() {
        assertEquals(78,MekanismWindWorldModels.faces.count { it.first==0 })
        assertEquals(48,MekanismWindWorldModels.faces.count { it.first==1 })
        val bounds = MekanismWindWorldModels.bounds
        for ((_,face) in MekanismWindWorldModels.faces) {
            for (p in face.positions) {
                assertTrue(p.x.isFinite() && p.y.isFinite() && p.z.isFinite())
                assertTrue(p.x.toDouble() in bounds.minX..bounds.maxX)
                assertTrue(p.y.toDouble() in bounds.minY..bounds.maxY)
                assertTrue(p.z.toDouble() in bounds.minZ..bounds.maxZ)
            }
            for (uv in face.uv) assertTrue(uv.x in 0f..1f && uv.y in 0f..1f)
        }
    }
    @Test fun `world facing and rotor transforms preserve source pivots and directions`() {
        val hub = Vec3f(.5f,4.5f,.5f)
        val tip = Vec3f(.5f,6.5f,.5f)
        fun close(expected: Vec3f, actual: Vec3f) {
            assertEquals(expected.x,actual.x,.00001f); assertEquals(expected.y,actual.y,.00001f); assertEquals(expected.z,actual.z,.00001f)
        }
        close(hub,MekanismWindWorldModels.rotor(127f)*hub)
        close(Vec3f(-1.5f,4.5f,.5f),MekanismWindWorldModels.rotor(90f)*tip)
        close(Vec3f(0f,4.5f,.5f),MekanismWindWorldModels.facing("west")*Vec3f(.5f,4.5f,0f))
        close(Vec3f(1f,4.5f,.5f),MekanismWindWorldModels.facing("east")*Vec3f(.5f,4.5f,0f))
        assertTrue(MekanismWindWorldModels.rotor(Float.MAX_VALUE)._0.array.all(Float::isFinite))
        assertFailsWith<IllegalArgumentException> { MekanismWindWorldModels.rotor(Float.NaN) }
    }
}
