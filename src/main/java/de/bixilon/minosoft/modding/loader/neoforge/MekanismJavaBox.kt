/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.Axes
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.abs

/** Pinned ModelPart.Cube net and pose translated to ordinary native face coordinates. */
internal data class MekanismJavaBox(
    val name: String,
    val from: Vec3f,
    val size: Vec3f,
    val uv: Vec2f,
    val pivot: Vec3f = Vec3f.EMPTY,
    val rotation: Vec3f = Vec3f.EMPTY,
    val mirror: Boolean = false,
    val deformation: Float = 0f,
) {
    init {
        require(deformation.isFinite() && deformation in 0f..16f)
        require(name.isNotBlank() && name.length <= 128)
        for (axis in Axes.VALUES) {
            require(from[axis].isFinite() && from[axis] in -256f..256f)
            require(size[axis].isFinite() && size[axis] >= 0f && size[axis] <= 256f)
            require(pivot[axis].isFinite() && pivot[axis] in -256f..256f)
            require(rotation[axis].isFinite() && rotation[axis] in -7f..7f)
        }
        require(Axes.VALUES.count { size[it] > 0f } >= 2)
        require(uv.x.isFinite() && uv.y.isFinite() && uv.x in 0f..4096f && uv.y in 0f..4096f)
    }

    data class Face(val positions: List<Vec3f>, val uv: List<Vec2f>)

    fun faces(textureSize: Vec2f, runner: Boolean): List<Face> {
        require(textureSize.x.isFinite() && textureSize.y.isFinite() && textureSize.x in 1f..4096f && textureSize.y in 1f..4096f)
        val pose = MMat4f().apply {
            translateAssign(.5f, .5f, .5f)
            rotateZAssign(PI.toFloat())
            if (runner) translateYAssign(-1f)
            translateAssign(pivot / 16f)
            rotateZAssign(rotation.z)
            rotateYAssign(rotation.y)
            rotateXAssign(rotation.x)
        }.unsafe
        val x0 = if (mirror) from.x + size.x + deformation else from.x - deformation
        val x1 = if (mirror) from.x - deformation else from.x + size.x + deformation
        val y0 = from.y - deformation; val y1 = from.y + size.y + deformation
        val z0 = from.z - deformation; val z1 = from.z + size.z + deformation
        val vertices = listOf(Vec3f(x0,y0,z0), Vec3f(x1,y0,z0), Vec3f(x1,y1,z0), Vec3f(x0,y1,z0),
            Vec3f(x0,y0,z1), Vec3f(x1,y0,z1), Vec3f(x1,y1,z1), Vec3f(x0,y1,z1)).map { pose * (it / 16f) }
        val u0 = uv.x; val u1 = u0 + size.z; val u2 = u1 + size.x
        val u3 = u2 + size.x; val u4 = u2 + size.z; val u5 = u4 + size.x
        val v0 = uv.y; val v1 = v0 + size.z; val v2 = v1 + size.y
        val rectangles = listOf(listOf(u1,v0,u2,v1), listOf(u2,v1,u3,v0), listOf(u0,v1,u1,v2),
            listOf(u1,v1,u2,v2), listOf(u2,v1,u4,v2), listOf(u4,v1,u5,v2))
        return POLYGONS.indices.flatMap { index ->
            val rect = rectangles[index]
            val positions = POLYGONS[index].map(vertices::get)
            val a = positions[1]-positions[0]; val b = positions[2]-positions[0]
            val cross = Vec3f(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x)
            if (cross.x*cross.x+cross.y*cross.y+cross.z*cross.z < 1e-16f) return@flatMap emptyList()
            // Source polygons are outward CCW. Native item faces are clockwise; mirror reverses both arrays too.
            split(positions,Vec2f(rect[0],rect[1])/textureSize,Vec2f(rect[2],rect[3])/textureSize).map {
                if (mirror) it else Face(it.positions.reversed(),it.uv.reversed())
            }
        }
    }

    private fun split(positions: List<Vec3f>, start: Vec2f, end: Vec2f): List<Face> {
        fun cuts(a: Float,b: Float): List<Float> {
            require(abs(b-a)<=4f) { "Excessive source texture repetition: $name" }
            val values = mutableListOf(0f,1f)
            for (tile in floor(minOf(a,b)).toInt()+1..floor(maxOf(a,b)).toInt()) {
                val t = (tile-a)/(b-a)
                if (t>0f && t<1f) values += t
            }
            return values.sorted()
        }
        fun point(u: Float,v: Float) = positions[1]*(1f-u)*(1f-v)+positions[0]*u*(1f-v)+positions[2]*(1f-u)*v+positions[3]*u*v
        val us = cuts(start.x,end.x); val vs = cuts(start.y,end.y)
        val faces = mutableListOf<Face>()
        for (i in 0 until us.lastIndex) for (j in 0 until vs.lastIndex) {
            val u0 = us[i]; val u1 = us[i+1]; val v0 = vs[j]; val v1 = vs[j+1]
            val tileU = floor(start.x+(end.x-start.x)*(u0+u1)/2)
            val tileV = floor(start.y+(end.y-start.y)*(v0+v1)/2)
            fun uv(u: Float,v: Float) = Vec2f((start.x+(end.x-start.x)*u-tileU).coerceIn(0f,1f),(start.y+(end.y-start.y)*v-tileV).coerceIn(0f,1f))
            faces += Face(listOf(point(u1,v0),point(u0,v0),point(u0,v1),point(u1,v1)),listOf(uv(u1,v0),uv(u0,v0),uv(u0,v1),uv(u1,v1)))
        }
        return faces
    }

    companion object {
        private val POLYGONS = listOf(listOf(5,4,0,1), listOf(2,3,7,6), listOf(0,4,7,3), listOf(1,0,3,2), listOf(5,1,2,6), listOf(4,5,6,7))
    }
}
