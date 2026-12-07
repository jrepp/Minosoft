/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Post-multiplies the same X/Y/Z rotations as Mat4Operations without lookup-table quantization. */
internal fun MMat4f.rotateSkeletalExact(rotation: Vec3f) {
    if (rotation.x != 0f) {
        val c = cos(rotation.x); val s = sin(rotation.x)
        for (row in 0..3) {
            val a = this[row, 1]; val b = this[row, 2]
            this[row, 1] = a * c + b * s; this[row, 2] = -a * s + b * c
        }
    }
    if (rotation.y != 0f) {
        val c = cos(rotation.y); val s = sin(rotation.y)
        for (row in 0..3) {
            val a = this[row, 0]; val b = this[row, 2]
            this[row, 0] = a * c - b * s; this[row, 2] = a * s + b * c
        }
    }
    if (rotation.z != 0f) {
        val c = cos(rotation.z); val s = sin(rotation.z)
        for (row in 0..3) {
            val a = this[row, 0]; val b = this[row, 1]
            this[row, 0] = a * c + b * s; this[row, 1] = -a * s + b * c
        }
    }
}

private fun MMat4f.rotateGeckoAxis(angle: Float, first: Int, second: Int, fixed: Int, direction: Float) {
    if (angle == 0f) return
    // Minecraft's pose stack receives a JOML axis quaternion. Preserve its
    // float half-angle calculation and quaternion-to-matrix rounding.
    val half = angle * 0.5f
    val q = sin(half)
    var w = sqrt(1f - q * q)
    val shifted = half + (Math.PI / 2).toFloat()
    var wrapped = shifted - (shifted / (2 * Math.PI).toFloat()).toInt() * (2 * Math.PI).toFloat()
    if (wrapped < 0f) wrapped += (2 * Math.PI).toFloat()
    if (wrapped >= Math.PI.toFloat()) w = -w
    val ww = w * w; val qq = q * q
    val diagonal = ww - qq
    val cross = (q * w + q * w) * direction
    val unchanged = ww + qq
    for (row in 0..3) {
        val a = this[row, first]; val b = this[row, second]
        this[row, first] = a * diagonal + b * cross
        this[row, second] = -a * cross + b * diagonal
        this[row, fixed] *= unchanged
    }
}

/** GeckoLib post-multiplies Z, Y, then X for each bone. */
internal fun MMat4f.rotateGeckoExact(rotation: Vec3f) {
    rotateGeckoAxis(rotation.z, 0, 1, 2, 1f)
    rotateGeckoAxis(rotation.y, 0, 2, 1, -1f)
    rotateGeckoAxis(rotation.x, 1, 2, 0, 1f)
}

/** Outer entity rotations keep the existing X/Y/Z order, using pose-stack quaternion arithmetic. */
internal fun MMat4f.rotateSkeletalQuaternionExact(rotation: Vec3f) {
    rotateGeckoAxis(rotation.x, 1, 2, 0, 1f)
    // Gecko's mesh is already in the standing-facing basis. Compose the
    // reference's standing turn with yaw before undoing that baked basis;
    // the order is mathematically equivalent but preserves its float rounding.
    rotateGeckoAxis(Math.PI.toFloat() + rotation.y, 0, 2, 1, -1f)
    for (row in 0..3) {
        this[row, 0] = -this[row, 0]
        this[row, 2] = -this[row, 2]
    }
    rotateGeckoAxis(rotation.z, 0, 1, 2, 1f)
}

/** Applies the cube baker's existing X/Y/Z vector convention with precise trig. */
internal fun de.bixilon.kmath.vec.vec3.f.MVec3f.rotateSkeletalExact(rotation: Vec3f) {
    if (rotation.x != 0f) {
        val c = cos(rotation.x); val s = sin(rotation.x)
        val oldY = y; val oldZ = z
        y = oldY * c - oldZ * s; z = oldY * s + oldZ * c
    }
    if (rotation.y != 0f) {
        val c = cos(rotation.y); val s = sin(rotation.y)
        val oldX = x; val oldZ = z
        x = oldX * c - oldZ * s; z = oldX * s + oldZ * c
    }
    if (rotation.z != 0f) {
        val c = cos(rotation.z); val s = sin(rotation.z)
        val oldX = x; val oldY = y
        x = oldX * c - oldY * s; y = oldX * s + oldY * c
    }
}
