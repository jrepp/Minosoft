/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import java.util.Collections

/** Native local geometry indexed by the cell responsible for rendering it. */
class ModelFragments(parts: Map<Cell, List<ModelQuad>>) {
    data class Cell(val x: Int, val y: Int, val z: Int) {
        init { require(listOf(x,y,z).all { it in -16..16 }) }
        fun coordinates() = listOf(x,y,z)
    }
    val parts: Map<Cell,List<ModelQuad>> = Collections.unmodifiableMap(parts.mapValues { Collections.unmodifiableList(ArrayList(it.value)) })
    init { require(parts.size in 1..512 && parts.values.all { it.size<=4096 } && parts.values.sumOf { it.size } <= 65_536) }
    fun json(): List<Map<String,Any>> = parts.map { (cell,quads) -> mapOf("cell" to cell.coordinates(),"quads" to quads.map(ModelQuad::json)) }
    companion object {
        const val FIELD = "minosoft:fragments"
        fun read(value: Any): ModelFragments {
            require(value is List<*> && value.size in 1..512)
            val parts=linkedMapOf<Cell,List<ModelQuad>>();var count=0
            for(raw in value) {
                require(raw is Map<*,*> && raw.keys == setOf("cell","quads"))
                val coordinates=raw["cell"];require(coordinates is List<*> && coordinates.size == 3)
                val ints=coordinates.map { require(it is Number && it.toDouble()==it.toInt().toDouble());it.toInt() }
                val cell=Cell(ints[0],ints[1],ints[2]);require(!parts.containsKey(cell))
                val quads=raw["quads"];require(quads is List<*>);count+=quads.size;require(count<=65_536)
                parts[cell]=ModelQuad.read(quads)
            }
            return ModelFragments(parts)
        }
    }
}

/** World state supplies a model-local cell; null preserves the complete geometry. */
interface ModelFragmentState {
    fun modelFragmentCell(): ModelFragments.Cell?
}
