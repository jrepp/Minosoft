/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.mat.mat4.f.Mat4Operations
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoNormalMatrix
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource
import de.bixilon.kmath.vec.vec3.f.Vec3f

/** Z/Y/X axis operations from a native bone pose, expressed in the reference model basis. */
fun geckoReferenceNormalAxes(nativeRotation: Vec3f): List<FloatArray> {
    val rotation = Vec3f(-nativeRotation.x, nativeRotation.y, -nativeRotation.z)
    return listOf(Vec3f(0f, 0f, rotation.z), Vec3f(0f, rotation.y, 0f), Vec3f(rotation.x, 0f, 0f)).map { axis ->
        val matrix = MMat4f().apply { clearAssign(); rotateGeckoExact(axis) }
        FloatArray(9) { index -> matrix[index % 3, index / 3] }
    }
}

/** Reference-informed normal scale factors for finite scale inputs, including zero and reflections. */
fun geckoNormalScaleFactors(scale: Vec3f): FloatArray? {
    val components = floatArrayOf(scale.x, scale.y, scale.z)
    if (components.any { !it.isFinite() }) return null
    val uniform = scale.x == scale.y && scale.y == scale.z
    if (uniform && scale.x > 0f) return floatArrayOf(1f, 1f, 1f)
    val inverse = FloatArray(3) { 1f / components[it] }
    val reciprocalProduct = (inverse[0] * inverse[1]) * inverse[2]
    // Fitted to pinned binary observations. Keep float rounding and signed
    // non-finite behavior; the accumulator needs the full operation history.
    var estimate = Float.fromBits(1419967116 - reciprocalProduct.toBits() / 3)
    repeat(2) { estimate = estimate * (2f / 3f) + 1f / (3f * estimate * estimate * reciprocalProduct) }
    val sign = if (uniform) -1f else 1f
    return FloatArray(3) { (estimate * inverse[it]) * sign }
}

/** Initial standing-facing normal rotation for the controlled model-space replay. */
fun geckoReferenceInitialNormal(yaw: Float): FloatArray = geckoReferenceNormalAxes(Vec3f(0f, Math.PI.toFloat() + yaw, 0f))[1]

/** Append the native cube's Z/Y/X rotation in reference coordinates to its bone normal history. */
fun geckoReferenceCubeNormal(boneNormal: FloatArray, nativeCubeRotation: Vec3f): FloatArray {
    require(listOf(nativeCubeRotation.x, nativeCubeRotation.y, nativeCubeRotation.z).all(Float::isFinite))
    val matrix = GeckoNormalMatrix(boneNormal)
    for (axis in geckoReferenceNormalAxes(nativeCubeRotation)) matrix.rotate(axis)
    return matrix.snapshot()
}

/** Evaluates source normals in the supplied reference basis, in mesh face order. */
fun TransformInstance.geckoReferenceMeshNormals(initial: FloatArray, sources: List<GeckoMeshFaceNormalSource>): List<FloatArray> {
    val bones = geckoReferenceNormalMatrices(initial)
    val cubes = mutableMapOf<Pair<Int, Vec3f>, FloatArray>()
    return sources.map { face ->
        require(face.firstVertex >= 0 && face.normalMask in 0..7)
        val matrix = cubes.getOrPut(face.transform to face.source.nativeCubeRotation) {
            geckoReferenceCubeNormal(requireNotNull(bones[face.transform]) { "Unknown Gecko face transform" }, face.source.nativeCubeRotation)
        }
        val axis = face.source.referenceFaceNormal
        val result = FloatArray(3) { row -> (matrix[row] * axis.x + matrix[3 + row] * axis.y) + matrix[6 + row] * axis.z }
        for (index in 0..2) if (face.normalMask and (1 shl index) != 0) result[index] = kotlin.math.abs(result[index])
        result
    }
}

/** View and model rotations followed by the standing-mesh basis conversion. */
fun geckoReferenceInitialNormal(view: Mat4f, model: Mat4f): FloatArray {
    val combined = MMat4f()
    Mat4Operations.times(view, model, combined)
    return FloatArray(9) { index ->
        val column = index / 3
        combined[index % 3, column] * if (column == 1) 1f else -1f
    }
}

/** Applies a Gecko cube's pivot and rotation directly to an evaluated parent matrix. */
fun geckoSequentialCubePositionMatrix(parent: Mat4f, pivot: Vec3f, nativeCubeRotation: Vec3f): Mat4f {
    val matrix = MMat4f().apply { set(parent) }
    fun translate(value: Vec3f) {
        val translated = FloatArray(4) { row ->
            val z = matrix[row, 2] * value.z + matrix[row, 3]
            val y = matrix[row, 1] * value.y + z
            matrix[row, 0] * value.x + y
        }
        for (row in 0..3) matrix[row, 3] = translated[row]
    }
    translate(pivot)
    matrix.rotateGeckoExact(nativeCubeRotation)
    translate(-pivot)
    return matrix.unsafe
}

/** Evaluates cube position matrices in mesh face order; visibility is handled by the caller. */
fun TransformInstance.geckoSequentialMeshPositionMatrices(initial: Mat4f, sources: List<GeckoMeshFaceNormalSource>): List<Mat4f> {
    val bones = geckoSequentialPositionMatrices(initial)
    val cubes = mutableMapOf<Triple<Int, Vec3f?, Vec3f>, Mat4f>()
    return sources.map { face ->
        require(face.firstVertex >= 0)
        val source = face.source
        val rotation = source.nativeCubeRotation
        require(listOf(rotation.x, rotation.y, rotation.z).all(Float::isFinite))
        val pivot = source.cubePivot
        require(pivot == null || listOf(pivot.x, pivot.y, pivot.z).all(Float::isFinite))
        cubes.getOrPut(Triple(face.transform, pivot, rotation)) {
            val parent = requireNotNull(bones[face.transform]) { "Unknown Gecko face transform" }
            if (pivot == null) {
                require(rotation == Vec3f.EMPTY) { "Rotated Gecko face has no cube pivot" }
                parent
            } else geckoSequentialCubePositionMatrix(parent, pivot, rotation)
        }
    }
}
