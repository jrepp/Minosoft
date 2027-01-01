/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.system.opengl.probe

import de.bixilon.minosoft.gui.rendering.probe.*
import de.bixilon.minosoft.terrain.model.material.TerrainSemanticMaterialId
import de.bixilon.minosoft.terrain.model.mesh.TerrainArtifactStream
import de.bixilon.minosoft.terrain.model.mesh.TerrainPrimitiveTopology
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Test
import kotlin.test.*

class TerrainProbeGeometryTest {
    @Test fun `production ABI decode uses indexed positions and outward stored normals`() {
        stream(intArrayOf(2,1,0)).use { stream ->
            val mesh = assertNotNull(TerrainProbeGeometry.decode(stream, 1, 3, ProbeDomain.OPAQUE))
            assertEquals(1, mesh.triangleCount)
            val cross = (mesh.vertex(0,1)-mesh.vertex(0,0)).cross(mesh.vertex(0,2)-mesh.vertex(0,0))
            assertTrue(cross.z > 0)
            assertEquals(3L, mesh.revision)
        }
    }
    @Test fun `render origin relative source is normalized to section local geometry`() {
        stream(intArrayOf(0,1,2)).use { stream ->
            val mesh = assertNotNull(TerrainProbeGeometry.decode(stream, 1, 1, ProbeDomain.OPAQUE, ProbeVector(96f, 0f, 96f)))
            assertEquals(ProbeVector(-97f,-1f,-99f), mesh.vertex(0,0))
        }
    }
    @Test fun `malformed index and unsupported layouts fail before publishing`() {
        stream(intArrayOf(0,1,4)).use { stream ->
            assertFailsWith<IllegalArgumentException> { TerrainProbeGeometry.decode(stream, 1, 1, ProbeDomain.OPAQUE) }
        }
        TerrainArtifactStream("near:opaque", TerrainSemanticMaterialId("minosoft:terrain/opaque"), 4,
            ByteArray(12), 4, ByteBuffer.allocate(12).array()).use { stream ->
            assertFailsWith<IllegalArgumentException> { TerrainProbeGeometry.decode(stream, 1, 1, ProbeDomain.OPAQUE) }
        }
    }
    @Test fun `empty and collapsed geometry produce no invented surfaces`() {
        stream(intArrayOf(0,0,0)).use { stream ->
            assertNull(TerrainProbeGeometry.decode(stream, 1, 1, ProbeDomain.OPAQUE))
        }
    }
    private fun stream(indices: IntArray): TerrainArtifactStream {
        val data = ByteBuffer.allocate(3*84).order(ByteOrder.LITTLE_ENDIAN)
        val points = listOf(ProbeVector(-1f,-1f,-3f), ProbeVector(1f,-1f,-3f), ProbeVector(0f,1f,-3f))
        for ((index,p) in points.withIndex()) {
            val offset = index * 84
            data.putFloat(offset,p.x); data.putFloat(offset+4,p.y); data.putFloat(offset+8,p.z)
            data.putFloat(offset+16*4,1f)
        }
        val element = ByteBuffer.allocate(indices.size*4).order(ByteOrder.LITTLE_ENDIAN)
        indices.forEach(element::putInt)
        return TerrainArtifactStream("near:opaque", TerrainSemanticMaterialId("minosoft:terrain/opaque"), 84,
            data.array(), 4, element.array(), TerrainPrimitiveTopology.TRIANGLES)
    }
}
