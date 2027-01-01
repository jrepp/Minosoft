/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Load-time polygon partitioning. Cells not declared by the model attach to the nearest declared cell. */
object QuadCellSplitter {
    private const val EPSILON=1e-5
    private data class Polygon(val points: List<DoubleArray>, val source: ModelQuad)
    private class Budget {
        var work=0
        fun charge(size: Int) { work+=size;require(work<=4_000_000) { "Model partition work budget exceeded." } }
    }
    fun split(quads: List<ModelQuad>, declared: List<ModelFragments.Cell>): ModelFragments {
        require(quads.size<=4096 && declared.size in 1..512 && declared.toSet().size==declared.size)
        val budget=Budget()
        var cells: Map<ModelFragments.Cell,List<Polygon>> = mapOf(ModelFragments.Cell(0,0,0) to quads.map { quad ->
            Polygon(quad.vertices.map { v -> v.values().map(Float::toDouble).toDoubleArray() },quad)
        })
        for(axis in listOf(0,2,1)) {
            val next=linkedMapOf<ModelFragments.Cell,List<Polygon>>()
            for((cell,polygons) in cells) {
                for((coordinate,pieces) in planes(polygons,axis,budget)) {
                    val at=cell.coordinates().toMutableList();at[axis]=coordinate
                    next[ModelFragments.Cell(at[0],at[1],at[2])]=pieces
                }
            }
            require(next.size<=4096 && next.values.sumOf { it.size }<=65_536)
            cells=next
        }
        // Match the source's stable record-hash set traversal when nearest distances tie.
        val candidates=java.util.HashSet(declared)
        val result=declared.associateWith { mutableListOf<ModelQuad>() }
        var count=0
        for((cell,polygons) in cells) {
            val selected=if(cell in candidates) cell else candidates.minBy { key ->
                val x=key.x-cell.x;val y=key.y-cell.y;val z=key.z-cell.z;x*x+y*y+z*z
            }
            val offset=selected.coordinates()
            for(polygon in polygons) {
                count++;require(count<=65_536)
                val vertices=polygon.points.map { p ->
                    fun position(index: Int): Float {
                        val local=p[index]-offset[index]
                        return (if(abs(local)<EPSILON) 0.0 else if(abs(local-1)<EPSILON) 1.0 else local).toFloat()
                    }
                    ModelQuad.Vertex(position(0),position(1),position(2),p[3].toFloat(),p[4].toFloat(),p[5].toFloat(),p[6].toFloat(),p[7].toFloat())
                }
                // Split pieces are emitted as unculled quads by the source wrapper.
                result.getValue(selected)+=ModelQuad(vertices,polygon.source.texture,polygon.source.direction,true,tintIndex=polygon.source.tintIndex,color=polygon.source.color)
            }
        }
        return ModelFragments(result)
    }
    private fun planes(polygons: List<Polygon>, axis: Int, budget: Budget): Map<Int,List<Polygon>> {
        if(polygons.isEmpty()) return emptyMap()
        val minimum=polygons.minOf { poly -> poly.points.minOf { it[axis] } }
        val maximum=polygons.maxOf { poly -> poly.points.maxOf { it[axis] } }
        val first=ceil(minimum-EPSILON).toInt();val last=floor(maximum+EPSILON).toInt()
        require(first in -16..16 && last in -16..16)
        val result=linkedMapOf<Int,List<Polygon>>();var remainder=polygons
        for(plane in first..last) {
            val negative=mutableListOf<Polygon>();val positive=mutableListOf<Polygon>()
            for(polygon in remainder) {
                budget.charge(polygon.points.size)
                val signs=polygon.points.map { sign(it[axis]-plane) }
                if(signs.none { it<0 }) { positive+=polygon;continue }
                if(signs.none { it>0 }) { negative+=polygon;continue }
                val low=clip(polygon.points,axis,plane.toDouble(),false)
                val high=clip(polygon.points,axis,plane.toDouble(),true)
                if(low.size>=3) negative+=Polygon(low,polygon.source)
                if(high.size>=3) positive+=Polygon(high,polygon.source)
            }
            if(negative.isNotEmpty()) result[plane-1]=quadify(negative,budget)
            remainder=positive
        }
        if(remainder.isNotEmpty()) result[last]=quadify(remainder,budget)
        return result
    }
    private fun sign(value: Double)=if(abs(value)<EPSILON) 0 else if(value<0) -1 else 1
    private fun clip(points: List<DoubleArray>, axis: Int, plane: Double, positive: Boolean): List<DoubleArray> {
        val output=mutableListOf<DoubleArray>()
        var previous=points.last();var previousSign=sign(previous[axis]-plane)
        for(point in points) {
            val currentSign=sign(point[axis]-plane)
            if(previousSign*currentSign<0) {
                val t=(plane-previous[axis])/(point[axis]-previous[axis])
                output+=DoubleArray(8) { previous[it]*(1-t)+point[it]*t }.also { it[axis]=plane }
            }
            if(if(positive) currentSign>=0 else currentSign<=0) output+=point
            previous=point;previousSign=currentSign
        }
        return output
    }
    private fun quadify(polygons: List<Polygon>, budget: Budget): List<Polygon> = buildList {
        for(polygon in polygons) {
            val p=polygon.points;var index=1
            while(index+2<p.size) {
                add(Polygon(listOf(p[0],p[index],p[index+1],p[index+2]),polygon.source));index+=2
            }
            if(index+1<p.size) add(Polygon(listOf(p[0],p[index],p[index+1],p[index+1]),polygon.source))
        }
        require(size<=65_536);budget.charge(size)
    }
}
