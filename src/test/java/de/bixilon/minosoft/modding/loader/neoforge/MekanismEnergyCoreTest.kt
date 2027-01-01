/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import kotlin.test.*

class MekanismEnergyCoreTest {
    @Test
    fun `core has six outward unit faces and wrapped original model part net`() {
        val faces = MekanismEnergyCore.faces
        assertEquals(faces.size, 6)
        for (face in faces) {
            assertEquals(face.positions.size, 4)
            assertEquals(face.uv.size, 4)
            assertTrue(face.positions.all { listOf(it.x,it.y,it.z).all { component -> component == -.5f || component == .5f } })
            assertTrue(face.uv.all { it.x in 0f..1f && it.y in 0f..1f })
            val a = face.positions[1] - face.positions[0]
            val b = face.positions[2] - face.positions[0]
            val normal = Vec3f(a.y*b.z-a.z*b.y, a.z*b.x-a.x*b.z, a.x*b.y-a.y*b.x)
            val center = face.positions.reduce { x,y -> x+y } / 4f
            assertTrue(normal.x*center.x+normal.y*center.y+normal.z*center.z > 0, "Outward winding is required with source culling")
        }
        assertEquals(faces[0].uv[0].x, 1f)
        assertEquals(faces[1].uv[0].x, .5f)
        assertEquals(faces[4].uv[1].x, 0f, "Source east net starts at 32 pixels and repeats")
    }

    @Test
    fun `source pose retains fixed dimensions period and bounded bob independently of world direction`() {
        for (ticks in listOf(0.0, 15.0, 30.0, 60.0, 90.0, 120.0)) {
            val pose = MekanismEnergyCore.pose(ticks)
            val center = pose * Vec3f.EMPTY
            assertEquals(center.x, .5f, .00001f)
            assertEquals(center.z, .5f, .00001f)
            assertTrue(center.y in .44285f..0.55715f)
            val edge = pose * Vec3f(1f,0f,0f) - center
            assertEquals(edge.x*edge.x+edge.y*edge.y+edge.z*edge.z, .16f, .00001f)
            assertContentEquals(pose._0.array, MekanismEnergyCore.pose(ticks+360)._0.array)
        }
        assertFailsWith<IllegalArgumentException> { MekanismEnergyCore.pose(Double.NaN) }
        assertFailsWith<IllegalArgumentException> { MekanismEnergyCore.pose(-1.0) }
    }

    @Test
    fun `tier tint and energy opacity reject invalid data`() {
        val colors = mapOf("basic" to 0x5fffb8, "advanced" to 0xff806a, "elite" to 0x4bf8ff, "ultimate" to 0xf787ff, "creative" to 0x585858)
        for ((tier,rgb) in colors) {
            assertEquals(MekanismEnergyCore.color(tier,1f).rgb, rgb)
            assertEquals(MekanismEnergyCore.color(tier,1f).alpha,255)
            assertEquals(MekanismEnergyCore.color(tier,0f).alpha,0)
            assertEquals(MekanismEnergyCore.color(tier,.5f).alpha,127)
        }
        for (value in listOf(Float.NaN,Float.POSITIVE_INFINITY,-.1f,1.1f)) assertFailsWith<IllegalArgumentException> { MekanismEnergyCore.color("basic",value) }
        assertFailsWith<IllegalArgumentException> { MekanismEnergyCore.color("unknown",1f) }
    }
}
