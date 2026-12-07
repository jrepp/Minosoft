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

/** Runs the production normal and directional shading functions through transform feedback. */
internal class GeckoNormalPrecisionProbe(shadeSource: String) : AutoCloseable {
    private val shader: Int
    private val program: Int
    private val vao: Int
    private val output: Int

    init {
        val shade = shadeSource.replace("#include \"minosoft:tint\"", "")
        require(shade.contains("vec3 transformNormal(") && shade.contains("float getShade("))
        val source = """#version 330 core
            $shade
            uniform vec3 inputNormal;
            uniform mat4 inputTransform;
            uniform uint inputMask;
            out vec4 sampledNormal;
            void main() {
                vec3 n = applyFlatNormalCorrection(transformNormal(inputNormal, inputTransform), inputMask);
                sampledNormal = vec4(n, getShade(n));
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
            }
        """.trimIndent()
        shader = glCreateShader(GL_VERTEX_SHADER)
        glShaderSource(shader, source); glCompileShader(shader)
        check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
        program = glCreateProgram(); glAttachShader(program, shader)
        glTransformFeedbackVaryings(program, arrayOf("sampledNormal"), GL_INTERLEAVED_ATTRIBS)
        glLinkProgram(program)
        check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
        vao = glGenVertexArrays(); output = glGenBuffers()
    }

    fun sample(normal: FloatArray, transform: FloatArray, mask: Int): FloatArray {
        require(normal.size == 3 && transform.size == 16 && mask in 0..7)
        val previousProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val previousFeedback = glGetInteger(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING)
        val previousFeedbackBase = glGetIntegeri(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0)
        try {
            glUseProgram(program); glBindVertexArray(vao)
            glUniform3f(glGetUniformLocation(program, "inputNormal"), normal[0], normal[1], normal[2])
            glUniform1ui(glGetUniformLocation(program, "inputMask"), mask)
            glUniformMatrix4fv(glGetUniformLocation(program, "inputTransform"), false, BufferUtils.createFloatBuffer(16).put(transform).flip())
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, output)
            glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 4L * Float.SIZE_BYTES, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, output)
            glEnable(GL_RASTERIZER_DISCARD)
            try {
                glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, 0, 1); glEndTransformFeedback()
                val values = BufferUtils.createFloatBuffer(4)
                glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, values)
                return FloatArray(4) { values.get(it) }.also { require(it.all(Float::isFinite)) }
            } finally { glDisable(GL_RASTERIZER_DISCARD) }
        } finally {
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, previousFeedbackBase)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, previousFeedback)
            glBindVertexArray(previousVao); glUseProgram(previousProgram)
        }
    }

    override fun close() { glDeleteBuffers(output); glDeleteVertexArrays(vao); glDeleteProgram(program); glDeleteShader(shader) }
}
