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

import de.bixilon.minosoft.gui.rendering.probe.ProbeBvh
import de.bixilon.minosoft.gui.rendering.probe.ProbeMesh
import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceTracker
import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceType
import org.lwjgl.opengl.GL33.*

/** All names belong to the constructing render thread/context. No CPU geometry retained after upload. */
internal class OpenGlProbeResources(private val tracker: OpenGlResourceTracker) : AutoCloseable {
    private val names = ArrayList<Pair<OpenGlResourceType, Int>>()
    fun name(type: OpenGlResourceType, allocate: () -> Int): Int {
        val handle = allocate()
        tracker.created(type, handle)
        names.add(type to handle)
        return handle
    }
    fun program(vertex: String, fragment: String): Int {
        val program = name(OpenGlResourceType.PROGRAM, ::glCreateProgram)
        val shaders = ArrayList<Int>()
        try {
            for ((type, source) in listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment)) {
                val shader = glCreateShader(type)
                tracker.created(OpenGlResourceType.SHADER, shader)
                shaders.add(shader)
                glShaderSource(shader, source); glCompileShader(shader)
                check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
                glAttachShader(program, shader)
            }
            glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
        } finally {
            shaders.forEach { glDeleteShader(it); tracker.deleted(OpenGlResourceType.SHADER, it) }
        }
        return program
    }
    fun bufferTexture(values: FloatArray): Int {
        require(values.isNotEmpty() && values.size % 4 == 0)
        require(values.size / 4 <= glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE)) { "Geometry exceeds texture-buffer limit" }
        val buffer = name(OpenGlResourceType.BUFFER, ::glGenBuffers)
        glBindBuffer(GL_TEXTURE_BUFFER, buffer); glBufferData(GL_TEXTURE_BUFFER, values, GL_STATIC_DRAW)
        val texture = name(OpenGlResourceType.TEXTURE, ::glGenTextures)
        glBindTexture(GL_TEXTURE_BUFFER, texture); glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, buffer)
        return texture
    }
    override fun close() {
        var failure: Throwable? = null
        for ((type, handle) in names.asReversed()) try {
            when (type) {
                OpenGlResourceType.PROGRAM -> glDeleteProgram(handle)
                OpenGlResourceType.TEXTURE -> glDeleteTextures(handle)
                OpenGlResourceType.BUFFER -> glDeleteBuffers(handle)
                OpenGlResourceType.FRAMEBUFFER -> glDeleteFramebuffers(handle)
                OpenGlResourceType.VERTEX_ARRAY -> glDeleteVertexArrays(handle)
                else -> error("Unexpected probe resource")
            }
            tracker.deleted(type, handle)
        } catch (error: Throwable) { failure?.addSuppressed(error) ?: run { failure = error } }
        names.clear()
        if (failure != null) throw failure
    }
}

internal class OpenGlProbeMesh(mesh: ProbeMesh, tracker: OpenGlResourceTracker) : AutoCloseable {
    private val resources = OpenGlProbeResources(tracker)
    val objectId = mesh.objectId
    val materialId = mesh.materialId
    val domain = mesh.domain
    val revision = mesh.revision
    val digest = mesh.digest
    val bounds = mesh.bounds
    val triangleCount = mesh.triangleCount
    val vertices: Int
    val nodes: Int
    val nodeCount: Int
    val bytes: Long
    init {
        try {
            val bvh = ProbeBvh(mesh)
            bytes = Math.multiplyExact((bvh.vertices.size + bvh.nodes.size).toLong(), 4L)
            vertices = resources.bufferTexture(bvh.vertices)
            nodes = resources.bufferTexture(bvh.nodes)
            nodeCount = bvh.nodeCount
            check(glGetError() == GL_NO_ERROR) { "Probe geometry upload failed" }
        } catch (failure: Throwable) {
            try { resources.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
    override fun close() = resources.close()
}
