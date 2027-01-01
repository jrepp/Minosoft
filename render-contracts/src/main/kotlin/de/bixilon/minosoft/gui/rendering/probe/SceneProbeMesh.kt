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

/** Immutable geometry submission; one stable object/material/domain per mesh. */
class ProbeMesh(
    val objectId: Int,
    val materialId: Int,
    val domain: ProbeDomain,
    val revision: Long,
    positions: FloatArray,
) {
    private val positions: FloatArray
    val triangleCount: Int get() = positions.size / 9
    val bounds: ProbeBounds
    val digest: String
    init {
        require(objectId in 1..ProbeHit.MAX_ID && materialId in 1..ProbeHit.MAX_ID && revision >= 0)
        require(positions.isNotEmpty() && positions.size % 9 == 0 && positions.size <= MAX_TRIANGLES * 9)
        require(positions.all { it.isFinite() && kotlin.math.abs(it) <= 1_000_000f })
        this.positions = positions.copyOf()
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        val metadata = java.nio.ByteBuffer.allocate(16).putInt(objectId).putInt(materialId).putInt(domain.ordinal).putInt(positions.size)
        hash.update(metadata.array())
        val bytes = java.nio.ByteBuffer.allocate(positions.size * 4)
        positions.forEach(bytes::putFloat)
        hash.update(bytes.array())
        digest = java.util.HexFormat.of().formatHex(hash.digest())
        for (triangle in 0 until triangleCount) {
            val normal = (vertex(triangle, 1) - vertex(triangle, 0)).cross(vertex(triangle, 2) - vertex(triangle, 0))
            require(normal.dot(normal).isFinite() && normal.dot(normal) > 1e-16f) { "Degenerate triangle" }
        }
        fun axis(axis: Int, minimum: Boolean): Float = positions.indices.asSequence().filter { it % 3 == axis }
            .map { positions[it] }.let { if (minimum) it.min() else it.max() }
        bounds = ProbeBounds(ProbeVector(axis(0, true), axis(1, true), axis(2, true)),
            ProbeVector(axis(0, false), axis(1, false), axis(2, false)))
    }
    fun vertex(triangle: Int, corner: Int): ProbeVector {
        require(triangle in 0 until triangleCount && corner in 0..2)
        val offset = triangle * 9 + corner * 3
        return ProbeVector(positions[offset], positions[offset + 1], positions[offset + 2])
    }
    companion object { const val MAX_TRIANGLES = 65_536 }
}

/** Balanced, per-mesh acceleration data. Rebuilt only for a new geometry revision. */
class ProbeBvh(mesh: ProbeMesh) {
    // Two vec4 texels per node: min.xyz/left-or-negative-first, max.xyz/right-or-count.
    val nodes: FloatArray
    val vertices: FloatArray
    val nodeCount: Int get() = nodes.size / 8
    init {
        val order = (0 until mesh.triangleCount).toMutableList()
        val packed = ArrayList<Float>()
        fun build(start: Int, end: Int): Int {
            val node = packed.size / 8
            repeat(8) { packed.add(0f) }
            val minimum = FloatArray(3) { Float.POSITIVE_INFINITY }
            val maximum = FloatArray(3) { Float.NEGATIVE_INFINITY }
            for (index in start until end) for (corner in 0..2) for (axis in 0..2) {
                val value = mesh.vertex(order[index], corner)[axis]
                minimum[axis] = minOf(minimum[axis], value)
                maximum[axis] = maxOf(maximum[axis], value)
            }
            for (axis in 0..2) { packed[node * 8 + axis] = minimum[axis]; packed[node * 8 + 4 + axis] = maximum[axis] }
            if (end - start <= 4) {
                packed[node * 8 + 3] = (-start - 1).toFloat()
                packed[node * 8 + 7] = (end - start).toFloat()
            } else {
                val axis = (0..2).maxBy { maximum[it] - minimum[it] }
                order.subList(start, end).sortBy { triangle -> (0..2).sumOf { mesh.vertex(triangle, it)[axis].toDouble() } }
                val middle = (start + end) / 2
                packed[node * 8 + 3] = build(start, middle).toFloat()
                packed[node * 8 + 7] = build(middle, end).toFloat()
            }
            return node
        }
        build(0, order.size)
        nodes = packed.toFloatArray()
        vertices = FloatArray(mesh.triangleCount * 12)
        for ((index, triangle) in order.withIndex()) for (corner in 0..2) {
            val v = mesh.vertex(triangle, corner)
            val offset = index * 12 + corner * 4
            vertices[offset] = v.x; vertices[offset + 1] = v.y; vertices[offset + 2] = v.z
        }
    }
}
