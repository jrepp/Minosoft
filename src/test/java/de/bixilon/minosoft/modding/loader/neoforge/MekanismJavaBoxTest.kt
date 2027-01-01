/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import kotlin.math.PI
import kotlin.test.*

class MekanismJavaBoxTest {
    @Test
    fun `asymmetric box preserves source net pixels and native winding with mirror`() {
        for (mirror in listOf(false,true)) {
            val box = MekanismJavaBox("fixture", Vec3f.EMPTY, Vec3f(2f,3f,4f), Vec2f(5f,7f), mirror = mirror)
            val faces = box.faces(Vec2f(32f,32f), false)
            assertEquals(faces.size,6)
            val firstUv = faces[0].uv.toSet()
            assertEquals(firstUv,setOf(Vec2f(9f/32,7f/32), Vec2f(11f/32,7f/32),Vec2f(9f/32,11f/32),Vec2f(11f/32,11f/32)))
            val center = Vec3f(.5f-1f/16,.5f-1.5f/16,.5f+2f/16)
            for (face in faces) {
                val a = face.positions[1]-face.positions[0]
                val b = face.positions[2]-face.positions[0]
                val normal = Vec3f(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x)
                val delta = face.positions.reduce { p,q -> p+q } / 4f - center
                assertTrue(normal.x*delta.x+normal.y*delta.y+normal.z*delta.z < 0,"Native item winding must be clockwise")
            }
        }
    }

    @Test
    fun `model pose applies X then Y then Z around source pivot and runner translation before outer flip`() {
        val box = MekanismJavaBox("pose",Vec3f(16f),Vec3f(1f),Vec2f.EMPTY,
            Vec3f(0f,16f,0f),Vec3f((PI/2).toFloat()))
        val points = box.faces(Vec2f(32f),false).flatMap { it.positions }
        assertTrue(points.any { abs(it.x+ .5f)<.00001f && abs(it.y+ 1.5f)<.00001f && abs(it.z+ .5f)<.00001f })
        val runners = box.faces(Vec2f(32f),true).flatMap { it.positions }
        for (i in points.indices) {
            assertEquals(runners[i].x,points[i].x,.00001f)
            assertEquals(runners[i].y,points[i].y+1f,.00001f)
            assertEquals(runners[i].z,points[i].z,.00001f)
        }
    }

    @Test
    fun `all pinned opaque assemblies retain box counts and valid UVs`() {
        assertEquals(MekanismGearParts.scubaTank.size,9)
        assertEquals(MekanismGearParts.freeRunners.size,6)
        assertEquals(MekanismGearParts.armoredFreeRunners.size,16)
        assertEquals(MekanismGearParts.flamethrower.size,23)
        assertEquals(MekanismGearParts.armoredFreeRunners.count { it.mirror },7)
        for (definition in MekanismGearModels.definitions.values) {
            for (box in definition.boxes) for (face in box.faces(definition.textureSize,definition.runner)) {
                assertTrue(face.uv.all { it.x in 0f..1f && it.y in 0f..1f })
            }
        }
    }

    @Test
    fun `invalid sizes poses and overflowing nets reject before baking`() {
        for (size in listOf(Vec3f(0f),Vec3f(-1f),Vec3f(Float.NaN),Vec3f(Float.POSITIVE_INFINITY),Vec3f(257f))) {
            assertFailsWith<IllegalArgumentException> { MekanismJavaBox("bad",Vec3f.EMPTY,size,Vec2f.EMPTY) }
        }
        assertFailsWith<IllegalArgumentException> { MekanismJavaBox("bad",Vec3f.EMPTY,Vec3f(1f),Vec2f.EMPTY,rotation=Vec3f(Float.NaN)) }
        val box = MekanismJavaBox("net",Vec3f.EMPTY,Vec3f(16f),Vec2f.EMPTY)
        assertFailsWith<IllegalArgumentException> { box.faces(Vec2f(1f),false) }
        assertFailsWith<IllegalArgumentException> { box.faces(Vec2f(Float.NaN),false) }
    }

    @Test
    fun `source jetpack wing has two opposing finite plane faces`() {
        val box = MekanismJavaBox("plane",Vec3f.EMPTY,Vec3f(14f,2f,0f),Vec2f(62f,5f))
        val faces = box.faces(Vec2f(128f,64f),false)
        assertEquals(faces.size,2)
        assertEquals(faces[0].positions.toSet(),faces[1].positions.toSet())
        assertEquals(MekanismGlassGearParts.jetpack.size,21)
        assertEquals(MekanismGlassGearParts.scubaMask.size,28)
        assertEquals(MekanismGlassGearModels.definitions.getValue("jetpack_armored").boxes.size,29)
    }

    @Test
    fun `source mask net crossing atlas edge splits instead of stretching across array padding`() {
        val mouth = MekanismGlassGearParts.scubaMask.single { it.name=="mouthIntake" }
        val faces = mouth.faces(Vec2f(128f,64f),false)
        assertEquals(faces.size,7)
        assertTrue(faces.flatMap { it.uv }.all { it.x in 0f..1f && it.y in 0f..1f })
        assertTrue(faces.any { face -> face.uv.any { it.x==1f } })
        assertTrue(faces.any { face -> face.uv.any { it.x==0f } })
    }

    private fun abs(value: Float) = kotlin.math.abs(value)
    @Test fun `source deformation expands only positions and preserves UV net`() {
        val lower=MekanismDisassemblerParts.boxes.single { it.name=="bladeFrontLower" }
        assertEquals(lower.deformation,.01f)
        val inflated=lower.faces(Vec2f(64f,32f),false)
        val plain=lower.copy(deformation=0f).faces(Vec2f(64f,32f),false)
        assertEquals(inflated.map { it.uv },plain.map { it.uv })
        assertTrue(inflated.zip(plain).any { it.first.positions!=it.second.positions })
        for(invalid in listOf(Float.NaN,Float.POSITIVE_INFINITY,-.01f,16.01f)) assertFailsWith<IllegalArgumentException> { lower.copy(deformation=invalid) }
    }
}
