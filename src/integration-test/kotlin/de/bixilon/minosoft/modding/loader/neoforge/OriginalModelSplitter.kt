/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import java.net.URLClassLoader
import java.nio.file.Path

/** Test-only invocation of the splitter bundled inside the hash-checked original artifact. */
internal class OriginalModelSplitter(path: Path) : AutoCloseable {
    private val loader=URLClassLoader(arrayOf(path.toUri().toURL()),javaClass.classLoader)
    private fun type(name: String)=loader.loadClass("malte0811.modelsplitter.$name")
    private val vector=type("math.Vec3d")
    private val uv=type("model.UVCoords")
    private val vertex=type("model.Vertex")
    private val polygon=type("model.Polygon")
    private val model=type("model.OBJModel")
    private val split=type("SplitModel")
    private val cell=type("math.ModelSplitterVec3i")
    private val clumped=type("ClumpedModel")
    private fun vector(x: Float,y: Float,z: Float)=vector.getConstructor(Double::class.javaPrimitiveType,Double::class.javaPrimitiveType,Double::class.javaPrimitiveType).newInstance(x.toDouble(),y.toDouble(),z.toDouble())
    fun split(quads: List<ModelQuad>, cells: List<ModelFragments.Cell>): Map<ModelFragments.Cell,List<Face>> {
        val polygons=quads.mapIndexed { index,quad ->
            val points=quad.vertices.reversed().map { v -> vertex.getConstructor(vector,vector,uv).newInstance(
                vector(v.x,v.y,v.z),vector(v.nx,v.ny,v.nz),
                uv.getConstructor(Double::class.javaPrimitiveType,Double::class.javaPrimitiveType).newInstance(v.u.toDouble(),v.v.toDouble())) }
            polygon.getConstructor(List::class.java,Any::class.java).newInstance(points,index)
        }
        val geometry=model.getConstructor(List::class.java).newInstance(polygons)
        val partition=split.getConstructor(model).newInstance(geometry)
        val keys=cells.map { cell.getConstructor(Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType).newInstance(it.x,it.y,it.z) }
        val result=clumped.getConstructor(split,Set::class.java).newInstance(partition,java.util.HashSet(keys))
        val parts=clumped.getMethod("getClumpedParts").invoke(result) as Map<*,*>
        return parts.map { (key,value) ->
            fun coordinate(name: String)=(cell.getMethod(name).invoke(key) as Number).toInt()
            val at=ModelFragments.Cell(coordinate("x"),coordinate("y"),coordinate("z"))
            val faces=model.getMethod("getFaces").invoke(value) as List<*>
            at to faces.map { face ->
                val index=polygon.getMethod("getTexture").invoke(face) as Int
                val points=polygon.getMethod("getPoints").invoke(face) as List<*>
                Face(index,points.reversed().map { point ->
                    val pos=vertex.getMethod("position").invoke(point);val tex=vertex.getMethod("uv").invoke(point)
                    fun component(name: String)=(vector.getMethod(name).invoke(pos) as Number).toDouble()
                    doubleArrayOf(component("x"),component("y"),component("z"),
                        (uv.getMethod("u").invoke(tex) as Number).toDouble(),(uv.getMethod("v").invoke(tex) as Number).toDouble())
                })
            }
        }.toMap()
    }
    data class Face(val source: Int,val vertices: List<DoubleArray>)
    override fun close()=loader.close()
}
