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

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL15.*
import org.lwjgl.opengl.GL20.*
import org.lwjgl.opengl.GL30.*

/** Samples the pinned game's light include with signed normalized byte inputs. */
internal class GeckoPackedLightProbe(include: String) : AutoCloseable {
    private val shader: Int
    private val program: Int
    private val vao: Int
    private val output: Int
    init {
        require(include.contains("minecraft_mix_light"))
        val source = """#version 330 core
            ${include.removePrefix("#version 150")}
            uniform vec3 normalValue;
            uniform vec3 light0;
            uniform vec3 light1;
            out float observed;
            void main() {
                observed = minecraft_mix_light(light0, light1, normalValue, vec4(1.0)).r;
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
            }
        """.trimIndent()
        shader = glCreateShader(GL_VERTEX_SHADER); glShaderSource(shader, source); glCompileShader(shader)
        check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
        program = glCreateProgram(); glAttachShader(program, shader)
        glTransformFeedbackVaryings(program, arrayOf("observed"), GL_INTERLEAVED_ATTRIBS); glLinkProgram(program)
        check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
        vao = glGenVertexArrays(); output = glGenBuffers()
    }
    fun sample(bytes: IntArray): Float {
        require(bytes.size == 3 && bytes.all { it in -127..127 })
        val priorProgram = glGetInteger(GL_CURRENT_PROGRAM); val priorVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val priorFeedback = glGetInteger(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING); val priorBase = glGetIntegeri(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0)
        try {
            glUseProgram(program); glBindVertexArray(vao)
            glUniform3f(glGetUniformLocation(program, "normalValue"), bytes[0]/127f, bytes[1]/127f, bytes[2]/127f)
            // Unit light directions in the standalone capture's coordinate space.
            val length = kotlin.math.sqrt(1.53f)
            glUniform3f(glGetUniformLocation(program, "light0"), .2f/length, 1f/length, -.7f/length)
            glUniform3f(glGetUniformLocation(program, "light1"), -.2f/length, 1f/length, .7f/length)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, output); glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 4L, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, output); glEnable(GL_RASTERIZER_DISCARD)
            try {
                glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, 0, 1); glEndTransformFeedback()
                val result = BufferUtils.createFloatBuffer(1); glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, result)
                return result[0].also { require(it.isFinite()) }
            } finally { glDisable(GL_RASTERIZER_DISCARD) }
        } finally {
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, priorBase); glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, priorFeedback)
            glBindVertexArray(priorVao); glUseProgram(priorProgram)
        }
    }
    override fun close() { glDeleteBuffers(output); glDeleteVertexArrays(vao); glDeleteProgram(program); glDeleteShader(shader) }
}
