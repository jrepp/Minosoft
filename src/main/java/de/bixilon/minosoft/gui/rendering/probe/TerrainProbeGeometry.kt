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

import de.bixilon.minosoft.terrain.model.mesh.TerrainArtifactStream
import de.bixilon.minosoft.terrain.model.mesh.TerrainPrimitiveTopology
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Near terrain ABI: render-origin-relative float XYZ, followed by material inputs. */
object TerrainProbeGeometry {
    fun decode(stream: TerrainArtifactStream, id: Int, revision: Long, domain: ProbeDomain, sourceOffset: ProbeVector = ProbeVector.ZERO): ProbeMesh? {
        require(stream.vertexStrideBytes == 21 * 4) { "Unsupported near-terrain vertex ABI" }
        require(stream.indexElementBytes == 4) { "Unsupported near-terrain index ABI" }
        require(stream.vertices.size <= 16 * 1024 * 1024 && stream.indices.size <= 4 * 1024 * 1024)
        val count = stream.indices.size / 4
        val perPrimitive = stream.topology.indicesPerPrimitive
        val triangles = count / perPrimitive * if (perPrimitive == 4) 2 else 1
        require(triangles <= ProbeMesh.MAX_TRIANGLES)
        if (triangles == 0) return null
        val vertices = ByteBuffer.wrap(stream.vertices.copyBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val indices = ByteBuffer.wrap(stream.indices.copyBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val output = FloatArray(triangles * 9)
        var target = 0
        fun vertex(index: Int): ProbeVector {
            require(index >= 0 && index < vertices.limit() / stream.vertexStrideBytes)
            val offset = index * stream.vertexStrideBytes
            return ProbeVector(vertices.getFloat(offset), vertices.getFloat(offset+4), vertices.getFloat(offset+8)) - sourceOffset
        }
        val order = if (stream.topology == TerrainPrimitiveTopology.QUADS) intArrayOf(0,1,2,0,2,3) else intArrayOf(0,1,2)
        for (primitive in 0 until count / perPrimitive) for (triangle in 0 until order.size / 3) {
            val aIndex = indices.getInt((primitive * perPrimitive + order[triangle * 3]) * 4)
            val a = vertex(aIndex)
            var b = vertex(indices.getInt((primitive * perPrimitive + order[triangle * 3+1]) * 4))
            var c = vertex(indices.getInt((primitive * perPrimitive + order[triangle * 3+2]) * 4))
            // Production near vertices have outward normals but clockwise face order.
            val normalOffset = aIndex * stream.vertexStrideBytes + 14 * 4
            val normal = ProbeVector(vertices.getFloat(normalOffset), vertices.getFloat(normalOffset+4), vertices.getFloat(normalOffset+8))
            val cross = (b-a).cross(c-a)
            if (cross.dot(cross) <= 1e-16f) continue // Explicitly empty/collapsed faces carry no surface.
            if (cross.dot(normal) < 0f) { val swap = b; b = c; c = swap }
            for (v in listOf(a,b,c)) { output[target++] = v.x; output[target++] = v.y; output[target++] = v.z }
        }
        if (target == 0) return null
        return ProbeMesh(id, domain.ordinal + 1, domain, revision, output.copyOf(target))
    }
}
