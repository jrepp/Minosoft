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

import org.junit.jupiter.api.Test
import kotlin.test.*

class SceneProbeContractsTest {
    private val box = ProbeBox(ProbeBounds(ProbeVector(-1f, -1f, -4f), ProbeVector(1f, 1f, -3f)), 1, 2, ProbeDomain.OPAQUE)
    private val ray = ProbeRay(ProbeVector.ZERO, ProbeVector(0f, 0f, -1f), 0.05f, 20f)

    @Test fun `independent oracle distinguishes missing unexpected depth material and normal defects`() {
        val expected = assertNotNull(box.hit(ray))
        assertEquals(3f, expected.distance)
        assertEquals(ProbeVector(0f, 0f, 1f), expected.normal)
        assertTrue(SceneProbeComparison.compare(expected, ProbeObservation(expected)).passed)
        assertEquals(setOf(ProbeFailure.MISSING_SURFACE), SceneProbeComparison.compare(expected, ProbeObservation(null)).failures)
        assertEquals(setOf(ProbeFailure.UNEXPECTED_SURFACE), SceneProbeComparison.compare(null, ProbeObservation(expected)).failures)
        val corrupt = expected.copy(objectId = 3, materialId = 4, distance = 2f, normal = ProbeVector(0f, 1f, 0f))
        assertEquals(setOf(ProbeFailure.OBJECT_ID, ProbeFailure.MATERIAL_ID, ProbeFailure.DEPTH, ProbeFailure.NORMAL, ProbeFailure.INVALID_COLOR),
            SceneProbeComparison.compare(expected, ProbeObservation(corrupt, false)).failures)
    }
    @Test fun `parallel grazing inside and near plane cases are bounded`() {
        assertNull(box.hit(ray.copy(origin = ProbeVector(2f, 0f, 0f))))
        assertEquals(3f, box.hit(ray.copy(origin = ProbeVector(1f, 0f, 0f)))?.distance)
        assertEquals(0.5f, box.hit(ray.copy(origin = ProbeVector(0f, 0f, -3.5f)))?.distance)
        assertNull(box.hit(ray.copy(near = 4.1f)))
        assertNull(box.hit(ray.copy(domain = ProbeDomain.FOREGROUND)))
        assertFailsWith<IllegalArgumentException> { ray.copy(direction = ProbeVector.ZERO) }
        assertFailsWith<IllegalArgumentException> { ProbeVector(Float.NaN, 0f, 0f) }
    }
    @Test fun `camera unprojects device depth independently and rejects invalid cameras`() {
        val camera = ProbeCamera(projection(), ProbeVector.ZERO, 16, 16)
        val r = camera.ray(8, 8, ProbeDomain.OPAQUE)
        val expected = assertNotNull(box.hit(r))
        assertTrue(expected.distance > 3f)
        val depth = (20f / 19.95f - 1f / (19.95f * 3f))
        assertEquals(expected.distance, camera.distance(8, 8, depth), 0.0001f)
        assertFailsWith<IllegalArgumentException> { ProbeCamera(FloatArray(16), ProbeVector.ZERO, 16, 16) }
    }
    @Test fun `mesh copies input and bvh leaves cover every triangle once`() {
        val input = floatArrayOf(-1f,-1f,-3f, 1f,-1f,-3f, 1f,1f,-3f)
        val mesh = ProbeMesh(1, 2, ProbeDomain.OPAQUE, 1, input)
        input[0] = 100f
        assertEquals(-1f, mesh.vertex(0, 0).x)
        val tree = ProbeBvh(mesh)
        assertEquals(1, tree.nodeCount)
        assertEquals(-1f, tree.nodes[3])
        assertEquals(1f, tree.nodes[7])
        assertFailsWith<IllegalArgumentException> { ProbeMesh(1, 2, ProbeDomain.OPAQUE, 1, FloatArray(9)) }
        assertFailsWith<IllegalArgumentException> { ProbeMesh(1, 2, ProbeDomain.OPAQUE, 1, FloatArray(10)) }
    }
    @Test fun `stage evidence never converts draws into visible output`() {
        val evidence = ProbeStageEvidence(1, 2, 3, setOf(ProbeSubmissionStage.DRAWN))
        assertEquals(ProbeSubmissionStage.EXPECTED, evidence.firstMissing())
    }
    @Test fun `depth samples span both axes and remain unique for thin regions`() {
        val indices = ProbeDepthSampling.indices(64,64)
        assertEquals(64, indices.size)
        assertEquals(8, indices.map { it % 64 }.distinct().size)
        assertEquals(8, indices.map { it / 64 }.distinct().size)
        for ((w,h) in listOf(1 to 1, 1 to 256, 256 to 1, 3 to 19)) {
            val samples = ProbeDepthSampling.indices(w,h)
            assertEquals(samples.size, samples.distinct().size)
            assertTrue(samples.all { it in 0 until w*h })
        }
    }
    companion object {
        fun projection(): FloatArray {
            val near = 0.05f; val far = 20f
            return floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,-(far+near)/(far-near),-1f, 0f,0f,-2*far*near/(far-near),0f)
        }
    }
}
