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

import de.bixilon.minosoft.debug.DebugJson
import de.bixilon.minosoft.gui.rendering.probe.*
import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceTracker
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL33.*
import org.lwjgl.system.MemoryUtil.NULL
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.*

/** Real GPU execution, independent analytic world, and semantic failure injection. */
class OpenGlSceneProbeEngineTest {
    private val size = 16
    private val projection = floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,-20.05f/19.95f,-1f, 0f,0f,-2f/19.95f,0f)
    private val camera = ProbeCamera(projection, ProbeVector.ZERO, size, size)
    // Specification lives independently of the submitted meshes and selected draw list.
    private val boxes = listOf(
        box(1, 11, ProbeDomain.OPAQUE, -1.65f, -.63f, -4.2f, -.25f, .73f, -2.9f),
        box(2, 12, ProbeDomain.OPAQUE, .25f, -.63f, -5.2f, 1.75f, .73f, -4.1f),
        box(3, 13, ProbeDomain.TRANSLUCENT, -.9f, -.7f, -2.55f, .9f, .6f, -2.5f),
        box(4, 14, ProbeDomain.CUTOUT, -.8f, -.8f, -2.05f, -.2f, -.2f, -2f),
        box(5, 14, ProbeDomain.CUTOUT, .2f, .2f, -2.05f, .8f, .8f, -2f),
        box(6, 15, ProbeDomain.FOREGROUND, .015f, -.0361f, -.095f, .045f, -.0061f, .02f),
    )

    @Test fun `cached GPU geometry matches independent world and catches submission defects`() {
        assumeTrue(System.getenv("MINOSOFT_SCENE_PROBE_GPU_TEST") == "true")
        check(glfwInit())
        var window = NULL
        try {
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
            window = glfwCreateWindow(64, 64, "Scene probes", NULL, NULL)
            check(window != NULL)
            glfwMakeContextCurrent(window); GL.createCapabilities()
            runControls()
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            glfwTerminate()
        }
    }

    private fun runControls() {
        val tracker = OpenGlResourceTracker()
        val output = Path.of(System.getenv("MINOSOFT_SCENE_PROBE_OUTPUT") ?: ".run/acceptance/scene-probes")
        Files.createDirectories(output)
        val cases = arrayListOf<Map<String, Any>>()
        val oracle = ProbeBoxOracle(boxes)
        val meshes = boxes.map { mesh(it, 1) }
        OpenGlSceneProbeEngine(tracker).use { engine ->
            val parameterLookups = engine.uniformLocationQueries
            assertTrue(parameterLookups > 0)
            meshes.forEach { assertTrue(engine.submit(it)) }
            val metrics = engine.metrics()
            meshes.forEach { assertFalse(engine.submit(it)) }
            assertEquals(metrics, engine.metrics(), "Identical submissions uploaded again")
            for (domain in ProbeDomain.entries) {
                val rays = rays(domain)
                val expected = rays.map(oracle::expected)
                val cast = engine.cast(rays)
                val raster = engine.raster(size, size, projection, ProbeVector.ZERO, domain)
                assertTrue(expected.any { it != null }, "Fixture has no visible $domain pixels")
                val castFailures = compare(expected, cast)
                val rasterFailures = compare(expected, raster)
                assertEquals(0, castFailures, "Raycasting mismatch in $domain: " + expected.indices.filter { !SceneProbeComparison.compare(expected[it], cast[it], .01f).passed }.map { "$it: ${expected[it]} / ${cast[it]}" })
                assertEquals(0, rasterFailures, "Raster mismatch in $domain: " + expected.indices.filter { !SceneProbeComparison.compare(expected[it], raster[it], .01f).passed }.map { "$it: ${expected[it]} / ${raster[it]}" })
                val metricFailures = expected.indices.count { index ->
                    val hit = expected[index] ?: return@count false
                    kotlin.math.abs(camera.distance(index % size, index / size, assertNotNull(raster[index].windowDepth)) - hit.distance) > .01f
                }
                assertEquals(0, metricFailures, "Independent depth reconstruction failed")
                save(output, domain.name.lowercase(), expected, raster)
                cases.add(mapOf("name" to domain.name, "samples" to rays.size, "expectedHits" to expected.count { it != null },
                    "rayMismatches" to castFailures, "rasterMismatches" to rasterFailures, "deviceDepthMismatches" to metricFailures))
            }
            val expected = rays(ProbeDomain.OPAQUE).map(oracle::expected)
            val warmTargets = engine.metrics()
            assertEquals(2L, warmTargets.targetStorageAllocations)
            repeat(3) {
                assertEquals(0, compare(expected, engine.cast(rays(ProbeDomain.OPAQUE))))
                assertEquals(0, compare(expected, engine.raster(size, size, projection, ProbeVector.ZERO, ProbeDomain.OPAQUE)))
            }
            assertEquals(warmTargets.targetStorageAllocations, engine.metrics().targetStorageAllocations,
                "Alternating ray/raster requests reallocated target storage")
            assertEquals(warmTargets.targetStorageBytes, engine.metrics().targetStorageBytes)
            assertEquals(parameterLookups, engine.uniformLocationQueries, "Submission queried uniform locations")
            val larger = engine.raster(32, 32, projection, ProbeVector.ZERO, ProbeDomain.OPAQUE)
            assertTrue(larger.any { it.hit != null })
            val grownTargets = engine.metrics()
            assertEquals(3L, grownTargets.targetStorageAllocations)
            assertEquals(0, compare(expected, engine.raster(size, size, projection, ProbeVector.ZERO, ProbeDomain.OPAQUE)))
            assertEquals(grownTargets.targetStorageAllocations, engine.metrics().targetStorageAllocations,
                "Returning to a smaller viewport discarded retained target storage")
            assertEquals(grownTargets.targetStorageBytes, engine.metrics().targetStorageBytes)
            assertEquals(warmTargets.uploadedBytes, engine.metrics().uploadedBytes)
            cases.add(mapOf("name" to "retained_submission_state", "uniformLocationQueriesAtInitialization" to parameterLookups,
                "uniformLocationQueriesAfterSubmission" to engine.uniformLocationQueries,
                "allocationsAfterWarmup" to warmTargets.targetStorageAllocations,
                "allocationsAfterGrowthAndReuse" to grownTargets.targetStorageAllocations,
                "geometryUploadedDuringReuse" to (engine.metrics().uploadedBytes - warmTargets.uploadedBytes)))
            val noDraw = engine.raster(size, size, projection, ProbeVector.ZERO, ProbeDomain.OPAQUE, suppressedObject = 1)
            val suppressed = compare(expected, noDraw)
            assertTrue(suppressed > 0)
            assertEquals(0, compare(expected, engine.cast(rays(ProbeDomain.OPAQUE))), "Suppressed raster draw changed cache")
            save(output, "suppressed-draw", expected, noDraw)
            cases.add(mapOf("name" to "suppressed_draw", "detectedPixels" to suppressed, "rayCacheStillComplete" to true))
            assertTrue(engine.remove(1))
            val missing = engine.cast(rays(ProbeDomain.OPAQUE))
            val removed = compare(expected, missing)
            assertTrue(removed > 0)
            cases.add(mapOf("name" to "removed_mesh", "detectedPixels" to removed))
            assertTrue(engine.submit(meshes[0]))
            val corrupt = engine.raster(size, size, projection, ProbeVector.ZERO, ProbeDomain.OPAQUE, depthOffset = .01f)
            val badDepth = corrupt.indices.count { index ->
                val hit = expected[index] ?: return@count false
                kotlin.math.abs(camera.distance(index % size, index / size, assertNotNull(corrupt[index].windowDepth)) - hit.distance) > .01f
            }
            assertTrue(badDepth > 0)
            cases.add(mapOf("name" to "corrupt_device_depth", "detectedPixels" to badDepth))
            val beforeMove = engine.metrics()
            val translation = mapOf(1 to ProbeVector(10f, 0f, 0f))
            assertTrue(compare(expected, engine.cast(rays(ProbeDomain.OPAQUE), translation)) > 0)
            assertEquals(beforeMove.uploads, engine.metrics().uploads, "Transform update reuploaded geometry")
            assertEquals(beforeMove.uploadedBytes, engine.metrics().uploadedBytes)
            val changed = mesh(boxes[0].copy(bounds = ProbeBounds(ProbeVector(9f, 9f, -4f), ProbeVector(10f, 10f, -3f))), 2)
            assertTrue(engine.submit(changed))
            assertFailsWith<IllegalArgumentException> { engine.submit(meshes[0]) }
            assertFailsWith<IllegalArgumentException> { engine.submit(mesh(boxes[0], 2)) }
            assertTrue(engine.submit(mesh(boxes[0], 3)))
            assertEquals(0, compare(expected, engine.cast(rays(ProbeDomain.OPAQUE))))
            val beforeRevision = engine.metrics()
            assertFalse(engine.submit(mesh(boxes[0], 4)), "Identical bytes at a new revision uploaded again")
            assertEquals(beforeRevision.uploadedBytes, engine.metrics().uploadedBytes)
            assertFailsWith<IllegalArgumentException> { engine.submit(mesh(boxes[0], 3)) }
            val state = engine.metrics()
            val tooMany = FloatArray(ProbeMesh.MAX_TRIANGLES * 9)
            for (index in tooMany.indices) tooMany[index] = meshes[0].vertex((index / 9) % 12, (index / 3) % 3)[index % 3]
            // A deliberately small independent cache rejects a candidate without dropping its old revision.
            OpenGlSceneProbeEngine(tracker, 2048).use { limited ->
                limited.submit(meshes[0])
                assertFailsWith<IllegalArgumentException> { limited.submit(ProbeMesh(1, 11, ProbeDomain.OPAQUE, 2, tooMany)) }
                assertNotNull(limited.cast(listOf(ProbeRay(ProbeVector(-.5f, 0f, 0f), ProbeVector(0f, 0f, -1f), .05f, 20f))).single().hit)
            }
            assertEquals(state, engine.metrics())
            assertGlStateRestored(engine)
            cases.add(mapOf("name" to "submission_lifecycle", "sameRevisionNoUpload" to true, "translationNoUpload" to true, "newRevisionSameBytesNoUpload" to true,
                "staleAndReusedRevisionRejected" to true, "failedCandidateRetainsOldMesh" to true,
                "gpuStateRestored" to true, "metrics" to engine.metrics()))
        }
        assertEquals(0, tracker.snapshot().live, "GPU resources leaked")
        val report = mapOf("schema" to 1, "scope" to "independent analytic fixture / cached GPU ray and raster replay",
            "fullAcceptance" to "INCOMPLETE", "humanVisualAcceptance" to "UNREVIEWED",
            "vendor" to glGetString(GL_VENDOR), "renderer" to glGetString(GL_RENDERER), "version" to glGetString(GL_VERSION),
            "cases" to cases, "managedGpuObjectsAfterClose" to tracker.snapshot().live)
        Files.writeString(output.resolve("report.json"), DebugJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(report))
    }

    private fun assertGlStateRestored(engine: OpenGlSceneProbeEngine) {
        glViewport(1, 2, 31, 32); glEnable(GL_BLEND); glEnable(GL_SCISSOR_TEST)
        glDisable(GL_DEPTH_TEST); glDepthMask(false); glDepthFunc(GL_GREATER)
        glActiveTexture(GL_TEXTURE2); glPixelStorei(GL_PACK_ALIGNMENT, 8); glPixelStorei(GL_PACK_ROW_LENGTH, 23)
        engine.cast(rays(ProbeDomain.OPAQUE))
        assertTrue(glIsEnabled(GL_BLEND)); assertTrue(glIsEnabled(GL_SCISSOR_TEST)); assertFalse(glIsEnabled(GL_DEPTH_TEST))
        assertFalse(glGetBoolean(GL_DEPTH_WRITEMASK)); assertEquals(GL_GREATER, glGetInteger(GL_DEPTH_FUNC))
        assertEquals(GL_TEXTURE2, glGetInteger(GL_ACTIVE_TEXTURE)); assertEquals(8, glGetInteger(GL_PACK_ALIGNMENT))
        assertEquals(23, glGetInteger(GL_PACK_ROW_LENGTH))
        val viewport = IntArray(4); glGetIntegerv(GL_VIEWPORT, viewport)
        assertContentEquals(intArrayOf(1, 2, 31, 32), viewport)
        glDisable(GL_SCISSOR_TEST)
    }

    private fun rays(domain: ProbeDomain) = List(size * size) { camera.ray(it % size, it / size, domain) }
    private fun compare(expected: List<ProbeHit?>, actual: List<ProbeObservation>) = expected.indices.count {
        !SceneProbeComparison.compare(expected[it], actual[it], .01f).passed
    }
    private fun box(id: Int, material: Int, domain: ProbeDomain, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) =
        ProbeBox(ProbeBounds(ProbeVector(x0,y0,z0), ProbeVector(x1,y1,z1)), id, material, domain)

    private fun mesh(box: ProbeBox, revision: Long): ProbeMesh {
        val lo = box.bounds.min; val hi = box.bounds.max
        val vertices = listOf(ProbeVector(lo.x,lo.y,lo.z), ProbeVector(hi.x,lo.y,lo.z),
            ProbeVector(hi.x,hi.y,lo.z), ProbeVector(lo.x,hi.y,lo.z), ProbeVector(lo.x,lo.y,hi.z),
            ProbeVector(hi.x,lo.y,hi.z), ProbeVector(hi.x,hi.y,hi.z), ProbeVector(lo.x,hi.y,hi.z))
        val faces = intArrayOf(4,5,6,7, 1,0,3,2, 0,4,7,3, 5,1,2,6, 3,7,6,2, 0,1,5,4)
        val out = ArrayList<Float>()
        for (face in 0 until 6) for (corner in intArrayOf(0,1,2,0,2,3)) {
            val v = vertices[faces[face * 4 + corner]]
            out.add(v.x); out.add(v.y); out.add(v.z)
        }
        return ProbeMesh(box.objectId, box.materialId, box.domain, revision, out.toFloatArray())
    }
    private fun save(output: Path, name: String, expected: List<ProbeHit?>, actual: List<ProbeObservation>) {
        val image = BufferedImage(size * 16, size * 16, BufferedImage.TYPE_INT_RGB)
        for (index in actual.indices) {
            val hit = actual[index].hit
            val mismatch = !SceneProbeComparison.compare(expected[index], actual[index], .01f).passed
            val rgb = if (mismatch) 0xff00ff else if (hit == null) 0x202020 else (hit.objectId * 0x315779) and 0xffffff
            for (dy in 0..15) for (dx in 0..15) image.setRGB(index % size * 16 + dx, (size - 1 - index / size) * 16 + dy, rgb)
        }
        ImageIO.write(image, "png", output.resolve("$name.png").toFile())
        Files.writeString(output.resolve("$name.json"), DebugJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(
            mapOf("scope" to "analytic fixture / diagnostic GPU replay", "width" to size, "height" to size,
                "viewProjectionColumnMajor" to projection.toList(), "origin" to "bottom-left",
                "expected" to expected, "observed" to actual)))
    }
}
