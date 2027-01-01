/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.QuadBlockStateApply.Quad

/** Bounded exact-source OBJ subset. Unknown directives/materials and malformed geometry reject the candidate. */
class MekanismCableGeometry private constructor(private val groups: Map<String,List<Face>>) {
    private data class Face(val positions: List<Vec3f>, val uv: List<Vec2f>, val direction: Directions, val material: String)
    fun part(side: Int, mode: Int, tier: String): List<Quad> {
        require(side in 0..5 && mode in 0..5 && tier in tiers)
        val type = listOf("NORMAL","PUSH","PULL","NONE")[mode.coerceAtMost(3)]
        return groups.getValue(Directions.VALUES[side].name.lowercase()+type).map { face ->
            val center = face.material != "None" && mode < 4
            val texture = ResourceLocation.of("mekanism:block/models/multipart/${tier}_universal_cable"+(if (center) "" else "_vertical"))
            val positions = if (mode == 5) face.positions.map { point ->
                // Upstream: 270 degrees about the negative face normal = 90 about its normal.
                val v=point-Vec3f(.5f); val n=Directions.VALUES[side].vectorf
                val dot=n.x*v.x+n.y*v.y+n.z*v.z
                Vec3f(n.y*v.z-n.z*v.y,n.z*v.x-n.x*v.z,n.x*v.y-n.y*v.x)+n*dot+Vec3f(.5f)
            } else face.positions
            Quad(positions,face.uv,face.direction,texture)
        }
    }
    companion object {
        val tiers = listOf("basic","advanced","elite","ultimate")
        val asset = ResourceLocation.of("mekanism:models/block/transmitter_small.obj.mek")
        fun parse(bytes: ByteArray): MekanismCableGeometry {
            require(bytes.size <= 65_536)
            val vertices=ArrayList<Vec3f>(); val uv=ArrayList<Vec2f>(); val normals=ArrayList<Directions>()
            val groups=linkedMapOf<String,MutableList<Face>>()
            val names=Directions.VALUES.flatMap { side -> listOf("NORMAL","PUSH","PULL","NONE").map { side.name.lowercase()+it } }.toSet()
            val materials=setOf("None")+listOf("Down","Up","North","South","West","East").map { "CentreMaterial$it" }
            var group: String?=null; var material: String?=null; var faceCount=0
            val lines=bytes.toString(Charsets.UTF_8).lineSequence().toList();require(lines.size<=4096)
            for (line in lines) {
                require(line.length<=1024)
                val values=line.trim().split(Regex("\\s+")); val command=values[0]
                fun number(index: Int) = values[index].toFloat().also { require(it.isFinite() && it in -16f..16f) }
                when(command) {
                    "", "#" -> Unit
                    "mtllib" -> require(values==listOf("mtllib","transmitter_small.mtl"))
                    "o" -> { require(values.size==2 && values[1] in names && !groups.containsKey(values[1]));group=values[1];groups[values[1]]=arrayListOf() }
                    "usemtl" -> { require(values.size==2 && values[1] in materials);material=values[1] }
                    "v" -> { require(values.size==4 && vertices.size<4096);vertices+=Vec3f(number(1),number(2),number(3)) }
                    "vt" -> { require(values.size==3 && uv.size<4096);uv+=Vec2f(number(1),1f-number(2)) }
                    "vn" -> {
                        require(values.size==4 && normals.size<4096)
                        val vector=Vec3f(number(1),number(2),number(3))
                        normals+=requireNotNull(Directions.VALUES.find { it.vectorf.x==vector.x && it.vectorf.y==vector.y && it.vectorf.z==vector.z }) { "Unsupported cable normal" }
                    }
                    "f" -> {
                        require(values.size==5 && ++faceCount<=1024)
                        val indices=values.drop(1).map { token -> token.split('/').also { require(it.size==3) }.map { it.toInt().also { i -> require(i>0) } } }
                        require(indices.all { it[0] in 1..vertices.size && it[1] in 1..uv.size && it[2] in 1..normals.size })
                        val normal=normals[indices[0][2]-1]
                        require(indices.all { normals[it[2]-1]==normal })
                        // OBJ uses counterclockwise fronts; the native block mesh uses clockwise fronts.
                        val positions=indices.asReversed().map { vertices[it[0]-1] }
                        val coords=indices.asReversed().map { uv[it[1]-1] }
                        groups.getValue(requireNotNull(group))+=Face(positions,coords,normal,requireNotNull(material))
                    }
                    else -> throw IllegalArgumentException("Unsupported cable OBJ directive: $command")
                }
            }
            require(groups.keys==names && groups.values.all { it.isNotEmpty() })
            return MekanismCableGeometry(groups.mapValues { it.value.toList() })
        }
    }
}
