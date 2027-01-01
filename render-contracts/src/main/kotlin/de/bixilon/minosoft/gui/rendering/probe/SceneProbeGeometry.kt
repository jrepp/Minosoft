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
import kotlin.math.sqrt

/** Coordinates are relative to a pinned render origin, never absolute world floats. */
data class ProbeVector(val x: Float, val y: Float, val z: Float) {
    init { require(x.isFinite() && y.isFinite() && z.isFinite()) }
    operator fun plus(other: ProbeVector) = ProbeVector(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: ProbeVector) = ProbeVector(x - other.x, y - other.y, z - other.z)
    operator fun times(scale: Float) = ProbeVector(x * scale, y * scale, z * scale)
    fun dot(other: ProbeVector): Float = x * other.x + y * other.y + z * other.z
    fun cross(other: ProbeVector) = ProbeVector(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x)
    fun unit(): ProbeVector {
        val length = sqrt(x.toDouble() * x + y.toDouble() * y + z.toDouble() * z)
        require(length.isFinite() && length > 1e-12)
        return ProbeVector((x / length).toFloat(), (y / length).toFloat(), (z / length).toFloat())
    }
    operator fun get(axis: Int): Float = when (axis) { 0 -> x; 1 -> y; 2 -> z; else -> error("axis") }
    companion object { val ZERO = ProbeVector(0f, 0f, 0f) }
}

enum class ProbeDomain { OPAQUE, CUTOUT, TRANSLUCENT, FOREGROUND }

data class ProbeRay(
    val origin: ProbeVector,
    val direction: ProbeVector,
    val near: Float,
    val far: Float,
    val domain: ProbeDomain = ProbeDomain.OPAQUE,
) {
    init {
        require(near.isFinite() && far.isFinite() && near >= 0f && far > near && far <= 1_000_000f)
        require(abs(direction.dot(direction) - 1f) < 0.0001f) { "Ray direction must be normalized" }
    }
}

data class ProbeBounds(val min: ProbeVector, val max: ProbeVector) {
    init { require((0..2).all { min[it] <= max[it] }) }
    fun intersects(ray: ProbeRay): Boolean = entry(ray) != null
    fun entry(ray: ProbeRay): Float? {
        var low = ray.near
        var high = ray.far
        for (axis in 0..2) {
            val direction = ray.direction[axis]
            if (direction == 0f) {
                if (ray.origin[axis] < min[axis] || ray.origin[axis] > max[axis]) return null
                continue
            }
            val a = (min[axis] - ray.origin[axis]) / direction
            val b = (max[axis] - ray.origin[axis]) / direction
            low = maxOf(low, minOf(a, b))
            high = minOf(high, maxOf(a, b))
            if (low > high) return null
        }
        return low
    }
}

data class ProbeHit(val objectId: Int, val materialId: Int, val distance: Float, val normal: ProbeVector) {
    init {
        require(objectId in 1..MAX_ID && materialId in 1..MAX_ID)
        require(distance.isFinite() && distance >= 0f)
    }
    companion object { const val MAX_ID = 1_000_000 }
}

/** A world/fixture oracle. These surfaces must not be obtained from submitted render meshes. */
fun interface ProbeOracle { fun expected(ray: ProbeRay): ProbeHit? }

/** Analytic surfaces provide an independent oracle for canonical cuboids and water planes. */
data class ProbeBox(
    val bounds: ProbeBounds,
    val objectId: Int,
    val materialId: Int,
    val domain: ProbeDomain,
) {
    init { require(objectId in 1..ProbeHit.MAX_ID && materialId in 1..ProbeHit.MAX_ID) }
    fun hit(ray: ProbeRay): ProbeHit? {
        if (ray.domain != domain) return null
        var low = Float.NEGATIVE_INFINITY
        var high = Float.POSITIVE_INFINITY
        var entering = ProbeVector.ZERO
        var exiting = ProbeVector.ZERO
        for (axis in 0..2) {
            val d = ray.direction[axis]
            if (d == 0f) {
                if (ray.origin[axis] < bounds.min[axis] || ray.origin[axis] > bounds.max[axis]) return null
                continue
            }
            val a = (bounds.min[axis] - ray.origin[axis]) / d
            val b = (bounds.max[axis] - ray.origin[axis]) / d
            val sign = if (d > 0f) -1f else 1f
            val n = when (axis) { 0 -> ProbeVector(sign, 0f, 0f); 1 -> ProbeVector(0f, sign, 0f); else -> ProbeVector(0f, 0f, sign) }
            if (minOf(a, b) > low) { low = minOf(a, b); entering = n }
            if (maxOf(a, b) < high) { high = maxOf(a, b); exiting = n * -1f }
            if (low > high) return null
        }
        val distance = if (low >= ray.near) low else high
        if (distance < ray.near || distance > ray.far) return null
        return ProbeHit(objectId, materialId, distance, if (low >= ray.near) entering else exiting)
    }
}

class ProbeBoxOracle(boxes: List<ProbeBox>) : ProbeOracle {
    private val boxes = boxes.toList().also { require(it.size <= 4096) }
    override fun expected(ray: ProbeRay): ProbeHit? = boxes.mapNotNull { it.hit(ray) }.minByOrNull { it.distance }
}
