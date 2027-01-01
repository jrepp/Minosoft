/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class NeoForgeObjGeometryTest {
    private val vertices="v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\n"
    private val material="mtllib material.mtl\nusemtl face\n"
    private fun parse(text: String)=NeoForgeObjGeometry.parse(text.encodeToByteArray(),true,true,true,{ mapOf("face" to "test:block/face") })
    @Test fun `forward and relative indices preserve original triangle padding and flipped corner UVs`() {
        val forward=parse(material+"f 1/1 2/2 3/3\n"+vertices).single()
        val relative=parse(material+vertices+"f -3/-3 -2/-2 -1/-1\nv 7 0 0\nvt 0.5 0.5\n").single()
        assertEquals(forward.vertices,relative.vertices)
        assertEquals(forward.vertices[0],forward.vertices[1])
        assertEquals(forward.vertices[0].y,1f);assertEquals(forward.vertices[0].v,0f)
        assertEquals(forward.vertices.last().u,0f);assertEquals(forward.vertices.last().v,1f)
    }
    @Test fun `source polygon baking retains the original first four corners`() {
        val text=material+vertices+"v 1 1 0\nv 9 9 9\nvt 1 1\nvt 0.5 0.5\nf 1/1 2/2 4/4 3/3 5/5\n"
        val quads=parse(text);assertEquals(quads.size,1)
        assertTrue(quads.single().vertices.none { it.x==9f || it.y==9f || it.z==9f })
    }
    @Test fun `unsupported malformed nonfinite and excessive geometry rejects`() {
        val valid=material+vertices+"f 1/1 2/2 3/3\n"
        for(bad in listOf(valid+"call another.obj\n",valid.replace("v 1 0 0","v NaN 0 0"),valid.replace("f 1/1","f 0/1"),
            valid.replace("f 1/1","f 99/1"),valid.replace("v 1 0 0","v 17 0 0"),"#\n".repeat(16_385),"x".repeat(262_145))) {
            assertFails { parse(bad) }
        }
    }
}
