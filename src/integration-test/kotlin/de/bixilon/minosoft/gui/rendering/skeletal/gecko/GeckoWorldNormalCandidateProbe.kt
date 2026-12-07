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

/** Experimental positive-scale reference replay, never used by production shaders. */
internal class GeckoWorldNormalCandidateProbe(lightSource: String) : AutoCloseable {
    private val shader: Int
    private val program: Int
    private val vao: Int
    private val output: Int

    init {
        val source = """#version 330 core
            $lightSource
            uniform vec3 inputNormal;
            uniform mat4 inputTransform;
            uniform mat3 inverseView;
            uniform vec3 light0;
            uniform vec3 light1;
            out vec4 rawAndShade;
            out vec4 packedAndShade;
            void main() {
                mat3 transform = mat3(inputTransform);
                float det = determinant(transform);
                vec3 world = transpose(inverse(transform)) * inputNormal * pow(det, 1.0 / 3.0);
                vec3 view = transpose(inverseView) * world;
                vec3 packed = trunc(clamp(view, -1.0, 1.0) * 127.0) / 127.0;
                rawAndShade = vec4(view, minecraft_mix_light(light0, light1, view, vec4(1.0)).r);
                packedAndShade = vec4(packed, minecraft_mix_light(light0, light1, packed, vec4(1.0)).r);
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
            }
        """.trimIndent()
        shader = glCreateShader(GL_VERTEX_SHADER); glShaderSource(shader, source); glCompileShader(shader)
        check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
        program = glCreateProgram(); glAttachShader(program, shader)
        glTransformFeedbackVaryings(program, arrayOf("rawAndShade", "packedAndShade"), GL_INTERLEAVED_ATTRIBS)
        glLinkProgram(program); check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
        vao = glGenVertexArrays(); output = glGenBuffers()
    }

    fun sample(normal: FloatArray, transform: FloatArray, inverseView: FloatArray, directions: List<FloatArray>): FloatArray {
        require(normal.size == 3 && transform.size == 16 && inverseView.size == 9 && directions.size == 2)
        val previousProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val previousFeedback = glGetInteger(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING)
        val previousFeedbackBase = glGetIntegeri(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0)
        try {
            glUseProgram(program); glBindVertexArray(vao)
            glUniform3f(glGetUniformLocation(program, "inputNormal"), normal[0], normal[1], normal[2])
            glUniformMatrix4fv(glGetUniformLocation(program, "inputTransform"), false, BufferUtils.createFloatBuffer(16).put(transform).flip())
            glUniformMatrix3fv(glGetUniformLocation(program, "inverseView"), false, BufferUtils.createFloatBuffer(9).put(inverseView).flip())
            for (i in 0..1) glUniform3f(glGetUniformLocation(program, "light$i"), directions[i][0], directions[i][1], directions[i][2])
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, output); glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 8L * Float.SIZE_BYTES, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, output); glEnable(GL_RASTERIZER_DISCARD)
            try {
                glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, 0, 1); glEndTransformFeedback()
                val values = BufferUtils.createFloatBuffer(8); glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, values)
                return FloatArray(8) { values.get(it) }.also { require(it.all(Float::isFinite)) }
            } finally { glDisable(GL_RASTERIZER_DISCARD) }
        } finally {
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, previousFeedbackBase)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, previousFeedback)
            glBindVertexArray(previousVao); glUseProgram(previousProgram)
        }
    }
    override fun close() { glDeleteBuffers(output); glDeleteVertexArrays(vao); glDeleteProgram(program); glDeleteShader(shader) }
}
