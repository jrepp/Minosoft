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

/** Runs the native skeletal position expressions on four vertices with transform feedback. */
internal object GeckoVertexPrecisionProbe {
    fun capture(positions: FloatArray, transform: FloatArray, projection: FloatArray): List<FloatArray> {
        require(positions.size == 12 && transform.size == 16 && projection.size == 16)
        val previousProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val previousArray = glGetInteger(GL_ARRAY_BUFFER_BINDING)
        val previousFeedback = glGetInteger(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING)
        val previousFeedbackBase = glGetIntegeri(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0)
        val source = """#version 330 core
            layout(location = 0) in vec3 inPosition;
            uniform mat4 transform;
            uniform mat4 projection;
            out vec4 worldPosition;
            out vec4 clipPosition;
            void main() {
                vec4 position = transform * vec4(inPosition, 1.0);
                gl_Position = projection * position;
                worldPosition = position;
                clipPosition = gl_Position;
            }
        """.trimIndent()
        val shader = glCreateShader(GL_VERTEX_SHADER)
        val program = glCreateProgram()
        val vao = glGenVertexArrays()
        val vertexBuffer = glGenBuffers()
        val feedbackBuffer = glGenBuffers()
        try {
            glShaderSource(shader, source); glCompileShader(shader)
            check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
            glAttachShader(program, shader)
            glTransformFeedbackVaryings(program, arrayOf("worldPosition", "clipPosition"), GL_INTERLEAVED_ATTRIBS)
            glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            glUseProgram(program); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer)
            val vertices = BufferUtils.createFloatBuffer(12).put(positions).flip()
            glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 0, 0L); glEnableVertexAttribArray(0)
            val matrix = BufferUtils.createFloatBuffer(16)
            matrix.put(transform).flip(); glUniformMatrix4fv(glGetUniformLocation(program, "transform"), false, matrix)
            matrix.clear(); matrix.put(projection).flip(); glUniformMatrix4fv(glGetUniformLocation(program, "projection"), false, matrix)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, feedbackBuffer)
            glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 4L * 8 * Float.SIZE_BYTES, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, feedbackBuffer)
            glEnable(GL_RASTERIZER_DISCARD)
            try {
                glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, 0, 4); glEndTransformFeedback()
                val output = BufferUtils.createFloatBuffer(4 * 8)
                glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, output)
                return List(4) { vertex -> FloatArray(8) { component -> output.get(vertex * 8 + component) }.also { require(it.all(Float::isFinite)) } }
            } finally {
                glDisable(GL_RASTERIZER_DISCARD)
            }
        } finally {
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, previousFeedbackBase)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, previousFeedback)
            glBindBuffer(GL_ARRAY_BUFFER, previousArray); glBindVertexArray(previousVao); glUseProgram(previousProgram)
            glDeleteBuffers(feedbackBuffer); glDeleteBuffers(vertexBuffer); glDeleteVertexArrays(vao)
            glDeleteProgram(program); glDeleteShader(shader)
        }
    }
    /** Test-only transform feedback for the reconstructed game-GUI depth path. */
    fun captureGuiDepth(positions: FloatArray, transform: FloatArray, guiScale: Float, guiUlpBias: Int): List<FloatArray> {
        require(positions.size == 12 && transform.size == 16 && guiScale.isFinite() && guiScale > 0 && guiUlpBias in -1..1)
        val previousProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val previousArray = glGetInteger(GL_ARRAY_BUFFER_BINDING)
        val previousFeedback = glGetInteger(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING)
        val previousFeedbackBase = glGetIntegeri(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0)
        val source = """#version 330 core
            layout(location = 0) in vec3 inPosition;
            uniform mat4 transform;
            uniform mat4 gameProjection;
            uniform mat4 gameModelView;
            uniform float guiScale;
            uniform int guiUlpBias;
            out vec4 observed;
            void main() {
                vec4 position = transform * vec4(inPosition, 1.0);
                float guiDepth = 100.0 + guiScale * (position.z - 0.5);
                if (guiDepth > 0.0 && guiUlpBias != 0) guiDepth = intBitsToFloat(floatBitsToInt(guiDepth) + guiUlpBias);
                vec4 clip = gameProjection * gameModelView * vec4(0.0, 0.0, guiDepth, 1.0);
                observed = vec4(position.z, guiDepth, clip.z, clip.w);
                gl_Position = clip;
            }
        """.trimIndent()
        val shader = glCreateShader(GL_VERTEX_SHADER); val program = glCreateProgram()
        val vao = glGenVertexArrays(); val vertexBuffer = glGenBuffers(); val feedbackBuffer = glGenBuffers()
        try {
            glShaderSource(shader, source); glCompileShader(shader)
            check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
            glAttachShader(program, shader)
            glTransformFeedbackVaryings(program, arrayOf("observed"), GL_INTERLEAVED_ATTRIBS)
            glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            glUseProgram(program); glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer)
            glBufferData(GL_ARRAY_BUFFER, BufferUtils.createFloatBuffer(12).put(positions).flip(), GL_STATIC_DRAW)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 0, 0L); glEnableVertexAttribArray(0)
            fun matrix(name: String, values: FloatArray) {
                glUniformMatrix4fv(glGetUniformLocation(program, name), false, BufferUtils.createFloatBuffer(16).put(values).flip())
            }
            matrix("transform", transform)
            matrix("gameProjection", floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,-0.0001f,0f, 0f,0f,-1.1f,1f))
            matrix("gameModelView", floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,0f, 0f,0f,-11000f,1f))
            glUniform1f(glGetUniformLocation(program, "guiScale"), guiScale)
            glUniform1i(glGetUniformLocation(program, "guiUlpBias"), guiUlpBias)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, feedbackBuffer)
            glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 4L * 4 * Float.SIZE_BYTES, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, feedbackBuffer)
            glEnable(GL_RASTERIZER_DISCARD)
            try {
                glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, 0, 4); glEndTransformFeedback()
                val output = BufferUtils.createFloatBuffer(16)
                glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, output)
                return List(4) { vertex -> FloatArray(4) { component -> output.get(vertex * 4 + component) }.also { require(it.all(Float::isFinite)) } }
            } finally { glDisable(GL_RASTERIZER_DISCARD) }
        } finally {
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, previousFeedbackBase)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, previousFeedback)
            glBindBuffer(GL_ARRAY_BUFFER, previousArray); glBindVertexArray(previousVao); glUseProgram(previousProgram)
            glDeleteBuffers(feedbackBuffer); glDeleteBuffers(vertexBuffer); glDeleteVertexArrays(vao)
            glDeleteProgram(program); glDeleteShader(shader)
        }
    }

}
