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

import de.bixilon.minosoft.gui.rendering.graph.resource.TransactionalGenerationStore
import de.bixilon.minosoft.gui.rendering.probe.*
import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceTracker
import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceType
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*

/**
 * Bounded diagnostic backend for GL 3.3, including Apple GL 4.1. Cached per-mesh
 * BVHs are traversed in fragment shaders. Raster diagnostics fetch the SAME
 * resident positions. Requests synchronously read back a bounded result; this
 * makes lease completion explicit and is not a gameplay lighting hot path.
 */
class OpenGlSceneProbeEngine(
    private val tracker: OpenGlResourceTracker,
    private val maximumGeometryBytes: Long = 64L * 1024 * 1024,
) : SceneProbeDevice {
    private class Entry(val active: TransactionalGenerationStore<OpenGlProbeMesh>, var current: OpenGlProbeMesh, var latestRevision: Long = current.revision)
    private val thread = Thread.currentThread()
    private val capabilities = org.lwjgl.opengl.GL.getCapabilities()
    private val resources = OpenGlProbeResources(tracker)
    private val entries = LinkedHashMap<Int, Entry>()
    private var closed = false
    private var geometryBytes = 0L
    private var uploads = 0L
    private var uploadedBytes = 0L
    private var casts = 0L
    private val rayProgram: Int
    private val rasterProgram: Int
    private val vao: Int
    private val rayTarget: OpenGlProbeTarget
    private val rasterTarget: OpenGlProbeTarget
    private val rayBindings: OpenGlProbeBindings
    private val rasterBindings: OpenGlProbeBindings
    val uniformLocationQueries: Int get() { requireOwner(); return rayBindings.locationQueries + rasterBindings.locationQueries }
    private val rayBuffer: Int
    private val rayTexture: Int
    private var width = 0
    private var height = 0

    init {
        require(maximumGeometryBytes in 1024..(512L * 1024 * 1024))
        OpenGlProbeState().use {
            try {
                rayProgram = resources.program(OpenGlProbeShaders.fullscreen, OpenGlProbeShaders.rayFragment)
                rasterProgram = resources.program(OpenGlProbeShaders.rasterVertex, OpenGlProbeShaders.rasterFragment)
                vao = resources.name(OpenGlResourceType.VERTEX_ARRAY, ::glGenVertexArrays)
                rayTarget = OpenGlProbeTarget(resources)
                rasterTarget = OpenGlProbeTarget(resources)
                rayBindings = OpenGlProbeBindings(rayProgram, true)
                rasterBindings = OpenGlProbeBindings(rasterProgram, false)
                rayBuffer = resources.name(OpenGlResourceType.BUFFER, ::glGenBuffers)
                glBindBuffer(GL_TEXTURE_BUFFER, rayBuffer)
                glBufferData(GL_TEXTURE_BUFFER, MAX_RAYS * 12L * 4, GL_DYNAMIC_DRAW)
                rayTexture = resources.name(OpenGlResourceType.TEXTURE, ::glGenTextures)
                glBindTexture(GL_TEXTURE_BUFFER, rayTexture); glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, rayBuffer)
                check(glGetError() == GL_NO_ERROR) { "Probe initialization failed" }
            } catch (failure: Throwable) {
                try { resources.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }

    /** New bytes are uploaded once, then atomically replace the old resident revision. */
    override fun submit(mesh: ProbeMesh): Boolean {
        requireOwner()
        val previous = entries[mesh.objectId]
        if (previous != null) {
            require(mesh.revision >= previous.latestRevision) { "Stale geometry submission" }
            if (mesh.revision == previous.latestRevision) {
                require(mesh.digest == previous.current.digest) { "Changed geometry reused a revision" }
                return false
            }
            if (mesh.digest == previous.current.digest) { previous.latestRevision = mesh.revision; return false }
        } else require(entries.size < MAX_MESHES) { "Probe mesh capacity reached" }
        // Includes old AND candidate bytes until replacement is complete.
        val maximumCandidate = mesh.triangleCount * 112L
        require(geometryBytes + maximumCandidate <= maximumGeometryBytes) { "Probe resident/candidate budget exceeded" }
        OpenGlProbeState().use {
            val candidate = OpenGlProbeMesh(mesh, tracker)
            if (previous == null) {
                entries[mesh.objectId] = Entry(TransactionalGenerationStore(candidate) { it.close() }, candidate)
            } else {
                val oldBytes = previous.current.bytes
                previous.active.replace { candidate }
                previous.current = candidate
                previous.latestRevision = mesh.revision
                geometryBytes -= oldBytes
            }
            geometryBytes += candidate.bytes
            uploads++; uploadedBytes += candidate.bytes
        }
        return true
    }

    override fun remove(objectId: Int): Boolean {
        requireOwner()
        val entry = entries.remove(objectId) ?: return false
        entry.active.close()
        geometryBytes -= entry.current.bytes
        return true
    }

    /** Translation changes instance state only; BVHs and positions remain resident. */
    override fun cast(rays: List<ProbeRay>, translations: Map<Int, ProbeVector>): List<ProbeObservation> {
        requireOwner()
        require(rays.isNotEmpty() && rays.size <= MAX_RAYS)
        require(translations.keys.all { it in entries })
        return OpenGlProbeState().use {
            target(rays.size, 1, rayTarget)
            val packed = FloatArray(rays.size * 12)
            rays.forEachIndexed { index, ray ->
                val base = index * 12
                packed[base] = ray.origin.x; packed[base+1] = ray.origin.y; packed[base+2] = ray.origin.z; packed[base+3] = ray.near
                packed[base+4] = ray.direction.x; packed[base+5] = ray.direction.y; packed[base+6] = ray.direction.z; packed[base+7] = ray.far
                packed[base+8] = ray.domain.ordinal.toFloat()
            }
            glBindBuffer(GL_TEXTURE_BUFFER, rayBuffer); glBufferSubData(GL_TEXTURE_BUFFER, 0, packed)
            activate(rayBindings)
            bindTexture(2, rayTexture)
            for ((id, entry) in entries) {
                val offset = translations[id] ?: ProbeVector.ZERO
                // Conservative per-request instance broad phase, independent of raster visibility.
                if (rays.none { ray -> ray.domain == entry.current.domain && entry.current.bounds.intersects(
                        ray.copy(origin = ray.origin - offset)) }) continue
                entry.active.acquire().use { lease ->
                    mesh(rayBindings, lease.value, offset)
                    glUniform1i(rayBindings.domain, lease.value.domain.ordinal)
                    glUniform1i(rayBindings.nodeCount, lease.value.nodeCount)
                    glDrawArrays(GL_TRIANGLES, 0, 3)
                    // Retain the lease until readback completes before any update/removal.
                }
            }
            casts++
            read()
        }
    }

    /** Diagnostic replay, not proof that a natural shader pack consumed this mesh. */
    override fun raster(
        width: Int, height: Int, viewProjection: FloatArray, eye: ProbeVector,
        domain: ProbeDomain, translations: Map<Int, ProbeVector>,
        suppressedObject: Int?, depthOffset: Float,
    ): List<ProbeObservation> {
        requireOwner()
        require(width in 1..256 && height in 1..256)
        require(viewProjection.size == 16 && viewProjection.all { it.isFinite() })
        require(depthOffset.isFinite() && depthOffset in -1f..1f)
        require(translations.keys.all { it in entries })
        return OpenGlProbeState().use {
            target(width, height, rasterTarget)
            activate(rasterBindings)
            glUniformMatrix4fv(rasterBindings.viewProjection, false, viewProjection)
            glUniform3f(rasterBindings.eye, eye.x, eye.y, eye.z)
            glUniform1f(rasterBindings.depthOffset, depthOffset)
            for ((id, entry) in entries) {
                if (id == suppressedObject || entry.current.domain != domain) continue
                entry.active.acquire().use { lease ->
                    mesh(rasterBindings, lease.value, translations[id] ?: ProbeVector.ZERO)
                    glDrawArrays(GL_TRIANGLES, 0, lease.value.triangleCount * 3)
                }
            }
            read()
        }
    }

    override fun metrics(): SceneProbeMetrics {
        requireOwner()
        return SceneProbeMetrics(entries.size, geometryBytes, uploads, uploadedBytes, casts,
            rayTarget.storageBytes + rasterTarget.storageBytes, rayTarget.allocations + rasterTarget.allocations)
    }

    private fun mesh(bindings: OpenGlProbeBindings, mesh: OpenGlProbeMesh, offset: ProbeVector) {
        bindTexture(0, mesh.vertices)
        if (bindings.nodes >= 0) bindTexture(1, mesh.nodes)
        glUniform1i(bindings.objectId, mesh.objectId)
        glUniform1i(bindings.materialId, mesh.materialId)
        glUniform3f(bindings.translation, offset.x, offset.y, offset.z)
    }

    private fun activate(bindings: OpenGlProbeBindings) {
        glUseProgram(bindings.program)
        glUniform1i(bindings.geometry, 0)
        if (bindings.nodes >= 0) glUniform1i(bindings.nodes, 1)
        if (bindings.rays >= 0) glUniform1i(bindings.rays, 2)
    }

    private fun bindTexture(unit: Int, texture: Int) {
        glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_BUFFER, texture)
    }

    private fun target(requestWidth: Int, requestHeight: Int, target: OpenGlProbeTarget) {
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0); glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0)
        glActiveTexture(GL_TEXTURE0)
        target.bind(requestWidth, requestHeight)
        width = requestWidth; height = requestHeight
        glViewport(0, 0, width, height); glBindVertexArray(vao)
        glDisable(GL_BLEND); glDisable(GL_CULL_FACE); glDisable(GL_SCISSOR_TEST); glDisable(GL_STENCIL_TEST)
        glDisable(GL_RASTERIZER_DISCARD); glDisable(GL_FRAMEBUFFER_SRGB); glDisable(GL_DITHER); glDisable(GL_POLYGON_OFFSET_FILL)
        glDisable(GL_DEPTH_CLAMP); glDisable(GL_SAMPLE_COVERAGE); glDisable(GL_SAMPLE_ALPHA_TO_COVERAGE)
        glDisable(GL_SAMPLE_MASK); glDisable(GL_MULTISAMPLE)
        glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LESS); glDepthMask(true); glDepthRange(0.0, 1.0)
        glColorMask(true, true, true, true); glPolygonMode(GL_FRONT_AND_BACK, GL_FILL)
        for (index in 0..2) glClearBufferfv(GL_COLOR, index, floatArrayOf(0f, 0f, 0f, 0f))
        glClearBufferfv(GL_DEPTH, 0, floatArrayOf(1f))
    }

    private fun read(): List<ProbeObservation> {
        val count = width * height
        glPixelStorei(GL_PACK_ALIGNMENT, 1); glPixelStorei(GL_PACK_ROW_LENGTH, 0)
        glPixelStorei(GL_PACK_SKIP_ROWS, 0); glPixelStorei(GL_PACK_SKIP_PIXELS, 0)
        val identity = BufferUtils.createFloatBuffer(count * 4)
        val normals = BufferUtils.createFloatBuffer(count * 4)
        val colors = BufferUtils.createFloatBuffer(count * 4)
        glReadBuffer(GL_COLOR_ATTACHMENT0); glReadPixels(0, 0, width, height, GL_RGBA, GL_FLOAT, identity)
        glReadBuffer(GL_COLOR_ATTACHMENT1); glReadPixels(0, 0, width, height, GL_RGBA, GL_FLOAT, normals)
        glReadBuffer(GL_COLOR_ATTACHMENT2); glReadPixels(0, 0, width, height, GL_RGBA, GL_FLOAT, colors)
        val depths = BufferUtils.createFloatBuffer(count)
        glReadPixels(0, 0, width, height, GL_DEPTH_COMPONENT, GL_FLOAT, depths)
        check(glGetError() == GL_NO_ERROR) { "Scene probe execution failed" }
        return List(count) { index ->
            val base = index * 4
            ProbeObservation(if (identity[base+3] == 0f) null else ProbeHit(identity[base].toInt(), identity[base+1].toInt(),
                identity[base+2], ProbeVector(normals[base], normals[base+1], normals[base+2])),
                (0..3).all { colors[base+it].isFinite() }, depths[index])
        }
    }

    private fun requireOwner() {
        check(Thread.currentThread() === thread) { "Scene probes require their owning render thread" }
        check(!closed) { "Scene probe engine is closed" }
        check(org.lwjgl.opengl.GL.getCapabilities() === capabilities) { "Scene probes require their owning OpenGL context" }
    }

    override fun close() {
        check(Thread.currentThread() === thread)
        if (closed) return
        check(org.lwjgl.opengl.GL.getCapabilities() === capabilities) { "Scene probe close requires its owning OpenGL context" }
        closed = true
        var failure: Throwable? = null
        for (entry in entries.values) try { entry.active.close() } catch (error: Throwable) {
            failure?.addSuppressed(error) ?: run { failure = error }
        }
        entries.clear(); geometryBytes = 0
        try { resources.close() } catch (error: Throwable) { failure?.addSuppressed(error) ?: run { failure = error } }
        if (failure != null) throw failure
    }
    companion object { const val MAX_RAYS = SceneProbeLimits.MAX_RAYS; const val MAX_MESHES = SceneProbeLimits.MAX_MESHES }
}
