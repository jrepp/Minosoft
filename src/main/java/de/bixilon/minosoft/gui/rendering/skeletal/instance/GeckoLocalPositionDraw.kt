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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager
import de.bixilon.minosoft.gui.rendering.skeletal.shader.GeckoFaceNormalShader
import de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh

/** Convert a reference-basis component to Minecraft's signed-byte normal value. */
fun packGeckoFaceNormal(value: Float): Float =
    (if (value.isNaN()) 0 else (value.coerceIn(-1f, 1f) * 127f).toInt()) / 127f

/** Draws a local-position Gecko mesh. The caller owns shader and normal state. */
fun drawGeckoLocalPositionMesh(mesh: Mesh, buffer: FloatUniformBuffer, matrices: List<Mat4f>, visible: BooleanArray, onBatch: ((Int, Int) -> Unit)? = null) {
    val perFace = when (mesh.buffer.primitive) {
        PrimitiveTypes.TRIANGLE -> 6
        PrimitiveTypes.QUAD -> 4
        else -> throw IllegalArgumentException("Unsupported Gecko mesh primitive")
    }
    require(mesh.buffer.supportsDrawRanges && visible.size == matrices.size &&
        mesh.buffer.vertices.toLong() == matrices.size.toLong() * perFace &&
        buffer.data.capacity() >= SkeletalManager.MAX_TRANSFORMS * Mat4f.LENGTH) { "Invalid Gecko local-position draw inputs" }
    for (base in matrices.indices step SkeletalManager.MAX_TRANSFORMS) {
        val count = minOf(SkeletalManager.MAX_TRANSFORMS, matrices.size - base)
        if ((base until base + count).none { visible[it] }) continue
        for (index in 0 until count) {
            val values = matrices[base + index]._0.array
            for (component in 0 until Mat4f.LENGTH) buffer.data.put(index * Mat4f.LENGTH + component, values[component])
        }
        buffer.upload(0, count * Mat4f.LENGTH - 1)
        onBatch?.invoke(base, count)
        var index = base
        while (index < base + count) {
            if (!visible[index]) { index++; continue }
            val first = index
            while (index < base + count && visible[index]) index++
            mesh.drawRange(first * perFace, (index - first) * perFace)
        }
    }
}

/** Combines local cube matrices with the Gecko block-light normal stream. */
fun drawGeckoLocalPositionLitMesh(mesh: Mesh, buffer: FloatUniformBuffer, matrices: List<Mat4f>, visible: BooleanArray,
                                  normals: List<FloatArray>, normalBuffer: FloatUniformBuffer, shader: GeckoFaceNormalShader) {
    require(normals.size == matrices.size && normals.all { it.size == 3 } &&
        normalBuffer.data.capacity() >= SkeletalManager.MAX_TRANSFORMS * 4) { "Invalid Gecko face normals" }
    require(shader.uniformTarget().hasUniform("uGeckoFaceNormalBuffer") &&
        shader.uniformTarget().hasUniform("uGeckoUseFaceNormals") && shader.uniformTarget().hasUniform("uGeckoFaceNormalBase")) {
        "Shader does not support the Gecko face-normal stream"
    }
    try {
        shader.geckoUseFaceNormals = true
        drawGeckoLocalPositionMesh(mesh, buffer, matrices, visible) { base, count ->
            for (index in 0 until count) {
                for (axis in 0..2) {
                    normalBuffer.data.put(index * 4 + axis, packGeckoFaceNormal(normals[base + index][axis]))
                }
                normalBuffer.data.put(index * 4 + 3, 0f)
            }
            normalBuffer.upload(0, count * 4 - 1)
            shader.geckoFaceNormalBase = base
        }
    } finally {
        shader.geckoUseFaceNormals = false
    }
}
