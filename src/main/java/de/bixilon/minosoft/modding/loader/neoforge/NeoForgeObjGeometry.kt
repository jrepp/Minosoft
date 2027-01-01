/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.Axes
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlin.math.abs
import kotlin.math.sqrt

/** Bounded pinned OBJ grammar; source normals/material references end in explicit native corners. */
object NeoForgeObjGeometry {
    private data class Index(val position: Int,val uv: Int?,val normal: Int?)
    private val DEFAULT_UV=listOf(0f to 0f,1f to 0f,1f to 1f,0f to 1f)
    fun parse(bytes: ByteArray,flipV: Boolean,automaticCulling: Boolean,shade: Boolean,
        materialLibrary: (String)->Map<String,String>,initialMaterials: Map<String,String> = emptyMap(), onQuad: ((String?, ModelQuad)->Unit)? = null): List<ModelQuad> {
        val positions=arrayListOf<Vec3f>();val uv=arrayListOf<Pair<Float,Float>>();val normals=arrayListOf<Vec3f>()
        val result=arrayListOf<ModelQuad>();var materials=initialMaterials;var texture: String?=null
        var libraries=0;val groups=hashSetOf<String>();var currentPart: String?=null
        val source=lines(bytes,262_144,16_384)
        // Positive OBJ references may address records declared later; negative references stay relative to their line.
        for(line in source) {
            val fields=line.split(Regex("\\s+"))
            fun number(index: Int)=fields[index].toFloat().also { require(it.isFinite() && it in -16f..16f) }
            when(fields[0]) {
                "v" -> { require(fields.size==4 && positions.size<8192);positions+=Vec3f(number(1),number(2),number(3)) }
                "vt" -> { require(fields.size in 3..4 && uv.size<8192);uv+=number(1) to number(2);if(fields.size==4) require(number(3)==0f) }
                "vn" -> {
                    require(fields.size==4 && normals.size<8192)
                    val normal=Vec3f(number(1),number(2),number(3));require(Axes.VALUES.all { normal[it] in -1.0001f..1.0001f })
                    require(normal.x*normal.x+normal.y*normal.y+normal.z*normal.z>0f);normals+=normal
                }
                else -> Unit
            }
        }
        val available=IntArray(3)
        for(line in source) {
            val fields=line.split(Regex("\\s+"));val command=fields[0]
            when(command) {
                "mtllib" -> { require(fields.size==2 && ++libraries<=8);materials=materialLibrary(fields[1]) }
                "usemtl" -> { require(fields.size>=2);texture=materials.getValue(fields.drop(1).joinToString(" ")) }
                "o","g" -> {
                    val name=fields.drop(1).joinToString(" ");require(name.length in 1..256 && groups.size<1024)
                    require(groups.add("$command:$name")) { "Duplicate OBJ group identity." }
                    currentPart=name
                }
                "s" -> require(fields.size==2 && fields[1].length<=32)
                "v" -> available[0]++
                "vt" -> available[1]++
                "vn" -> available[2]++
                "f" -> {
                    require(fields.size in 4..65 && result.size<4096)
                    fun index(value: String,size: Int,seen: Int): Int {
                        val raw=value.toInt();require(raw!=0)
                        return (if(raw>0) raw-1 else seen+raw).also { require(it in 0 until size) { "OBJ index is out of range." } }
                    }
                    val indices=fields.drop(1).map { token ->
                        val parts=token.split('/');require(parts.size in 1..3 && parts.all { it.isNotEmpty() })
                        Index(index(parts[0],positions.size,available[0]),parts.getOrNull(1)?.let { index(it,uv.size,available[1]) },parts.getOrNull(2)?.let { index(it,normals.size,available[2]) })
                    }
                    val recalculate=indices.any { it.normal==null }
                    val normal=if(recalculate) {
                        val a=positions[indices[0].position];val b=positions[indices[1].position]-a;val c=positions[indices[2].position]-a
                        val n=Vec3f(b.y*c.z-b.z*c.y,b.z*c.x-b.x*c.z,b.x*c.y-b.y*c.x)
                        val length=sqrt(n.x*n.x+n.y*n.y+n.z*n.z);require(length.isFinite() && length>0f)
                        n/length
                    } else normals[requireNotNull(indices[0].normal)]
                    // NeoForge 20.4 repeats the final triangle corner and uses only the first four polygon corners.
                    val selected=List(4) { indices[minOf(it,indices.lastIndex)] }
                    val vertices=selected.mapIndexed { ordinal,entry ->
                        val p=positions[entry.position];val tex=entry.uv?.let { uv[it] } ?: DEFAULT_UV[ordinal]
                        val n=if(recalculate) normal else normals[requireNotNull(entry.normal)]
                        ModelQuad.Vertex(p.x,p.y,p.z,tex.first,if(flipV) 1f-tex.second else tex.second,n.x,n.y,n.z)
                    }
                    val direction=Directions.VALUES.maxBy { it.vectorf.x*normal.x+it.vectorf.y*normal.y+it.vectorf.z*normal.z }
                    val cull=if(!automaticCulling) null else listOf(Directions.WEST,Directions.EAST,Directions.NORTH,Directions.SOUTH,Directions.DOWN,Directions.UP).find { side ->
                        val coordinate=if(side.negative) 0f else 1f
                        val component=normal[side.axis]
                        vertices.all { corner -> val v=when(side.axis) { Axes.X -> corner.x;Axes.Y -> corner.y;Axes.Z -> corner.z };abs(v-coordinate)<0.00001f } &&
                            (if(side.negative) component<0f else component>0f)
                    }
                    val quad=ModelQuad(vertices.asReversed(),requireNotNull(texture) { "OBJ face lacks a material." },direction,shade,cull)
                    result+=quad;onQuad?.invoke(currentPart,quad)
                }
                else -> throw IllegalArgumentException("Unsupported OBJ directive: $command")
            }
        }
        require(result.isNotEmpty()) { "OBJ model has no faces." }
        return result.toList()
    }
    internal fun lines(bytes: ByteArray,maximumBytes: Int,maximumLines: Int): List<String> {
        require(bytes.size<=maximumBytes)
        val text=Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        val lines=text.lineSequence().take(maximumLines+1).toList();require(lines.size<=maximumLines)
        return lines.map { require(it.length<=4096);it.trim() }.filter { it.isNotEmpty() && !it.startsWith('#') }
    }
}
