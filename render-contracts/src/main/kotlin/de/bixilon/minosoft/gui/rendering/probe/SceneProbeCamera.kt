/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.probe

import kotlin.math.abs

/** Column-major OpenGL matrix, bottom-left pixel coordinates and [0,1] device depth. */
class ProbeCamera(matrix: FloatArray, val eye: ProbeVector, val width: Int, val height: Int) {
    private val inverse: DoubleArray
    init {
        require(matrix.size == 16 && matrix.all { it.isFinite() })
        require(width in 1..16_384 && height in 1..16_384)
        val rows = Array(4) { row -> DoubleArray(8) { col ->
            if (col < 4) matrix[col * 4 + row].toDouble() else if (col - 4 == row) 1.0 else 0.0
        } }
        for (col in 0..3) {
            val pivot = (col..3).maxBy { abs(rows[it][col]) }
            require(abs(rows[pivot][col]) > 1e-12) { "Singular probe camera" }
            val swap = rows[col]; rows[col] = rows[pivot]; rows[pivot] = swap
            val scale = rows[col][col]
            for (index in 0..7) rows[col][index] /= scale
            for (row in 0..3) if (row != col) {
                val factor = rows[row][col]
                for (index in 0..7) rows[row][index] -= factor * rows[col][index]
            }
        }
        inverse = DoubleArray(16) { rows[it % 4][it / 4 + 4] }
    }
    fun point(x: Int, y: Int, depth: Float): ProbeVector {
        require(x in 0 until width && y in 0 until height && depth.isFinite() && depth in 0f..1f)
        val p = doubleArrayOf(2.0 * (x + 0.5) / width - 1, 2.0 * (y + 0.5) / height - 1, depth * 2.0 - 1, 1.0)
        val result = DoubleArray(4) { row -> (0..3).sumOf { inverse[it * 4 + row] * p[it] } }
        require(result.all { it.isFinite() } && abs(result[3]) > 1e-12)
        return ProbeVector((result[0] / result[3]).toFloat(), (result[1] / result[3]).toFloat(), (result[2] / result[3]).toFloat())
    }
    fun ray(x: Int, y: Int, domain: ProbeDomain): ProbeRay {
        val near = point(x, y, 0f) - eye
        val far = point(x, y, 1f) - eye
        return ProbeRay(eye, far.unit(), kotlin.math.sqrt(near.dot(near)), kotlin.math.sqrt(far.dot(far)), domain)
    }
    fun distance(x: Int, y: Int, depth: Float): Float {
        val offset = point(x, y, depth) - eye
        return kotlin.math.sqrt(offset.dot(offset))
    }
}
