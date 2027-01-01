/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import de.bixilon.minosoft.data.direction.Directions
import kotlin.math.cos
import kotlin.math.sin

/** Bounded native right-handed XYZ Euler orientation about an explicit model-space pivot. */
class ModelOrientation(origin: List<Float>, degrees: List<Float>) {
    private val origin=origin.toFloatArray()
    private val radians=degrees.map { Math.toRadians(it.toDouble()) }.toDoubleArray()
    init {
        require(origin.size==3 && degrees.size==3)
        require(origin.all { it.isFinite() && it in -16f..16f } && degrees.all { it.isFinite() && it in -360f..360f })
    }
    private fun rotate(x: Double,y: Double,z: Double): DoubleArray {
        val point=doubleArrayOf(x,y,z)
        // Rx*Ry*Rz: the rightmost rotation acts first, matching quaternion rotationXYZ.
        for(axis in 2 downTo 0) {
            val a=(axis+1)%3;val b=(axis+2)%3
            val old=point[a];val c=cos(radians[axis]);val s=sin(radians[axis])
            point[a]=old*c-point[b]*s;point[b]=old*s+point[b]*c
        }
        return point
    }
    fun apply(positions: FloatArray) {
        require(positions.size==12)
        for(index in 0..3) {
            val at=index*3
            val point=rotate((positions[at]-origin[0]).toDouble(),(positions[at+1]-origin[1]).toDouble(),(positions[at+2]-origin[2]).toDouble())
            for(axis in 0..2) positions[at+axis]=(point[axis]+origin[axis]).toFloat()
        }
    }
    fun direction(direction: Directions): Directions {
        val n=rotate(direction.vector.x.toDouble(),direction.vector.y.toDouble(),direction.vector.z.toDouble())
        return Directions.VALUES.maxBy { it.vector.x*n[0]+it.vector.y*n[1]+it.vector.z*n[2] }
    }
    companion object {
        const val FIELD="minosoft:orientation"
        fun read(value: Any): ModelOrientation {
            require(value is Map<*,*> && value.keys==setOf("origin","degrees"))
            fun vector(name: String): List<Float> {
                val array=value[name];require(array is List<*> && array.size==3)
                return array.map { require(it is Number);it.toFloat() }
            }
            return ModelOrientation(vector("origin"),vector("degrees"))
        }
    }
}
