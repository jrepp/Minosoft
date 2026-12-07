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
import org.lwjgl.opengl.GL31.*

/** Runs the actual skeletal vertex include and retains its tint output. */
internal class GeckoSkeletalVertexShadeProbe(vertexSource: String, bufferSource: String, shadeSource: String) : AutoCloseable {
    private val shader: Int
    private val program: Int
    private val vao: Int
    private val output: Int
    private val transforms: Int
    private val faceNormals: Int

    init {
        val shade = shadeSource.replace("#include \"minosoft:tint\"", "")
        val vertex = vertexSource.replace("#include \"minosoft:skeletal/buffer\"", bufferSource)
            .replace("#include \"minosoft:skeletal/shade\"", shade)
        require(!vertex.contains("#include") && vertex.contains("void run_skeletal("))
        val source = """#version 330 core
            #define TRANSFORMS 64
            #define MINOSOFT_SKELETAL_FULL_NORMAL
            #define MINOSOFT_GECKO_FACE_STREAM
            out vec4 finTintColor;
            out vec3 finFragmentPosition;
            $vertex
            uniform uint probePacked;
            void main() { run_skeletal(probePacked, vec3(0.0)); }
        """.trimIndent()
        shader = glCreateShader(GL_VERTEX_SHADER); glShaderSource(shader, source); glCompileShader(shader)
        check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
        program = glCreateProgram(); glAttachShader(program, shader)
        glTransformFeedbackVaryings(program, arrayOf("finTintColor"), GL_INTERLEAVED_ATTRIBS)
        glLinkProgram(program); check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
        val block = glGetUniformBlockIndex(program, "uSkeletalBuffer")
        check(block != GL_INVALID_INDEX); glUniformBlockBinding(program, block, 0)
        val faceBlock = glGetUniformBlockIndex(program, "uGeckoFaceNormalBuffer")
        check(faceBlock != GL_INVALID_INDEX); glUniformBlockBinding(program, faceBlock, 1)
        vao = glGenVertexArrays(); output = glGenBuffers(); transforms = glGenBuffers(); faceNormals = glGenBuffers()
    }

    fun sample(normal: FloatArray, transform: FloatArray, mask: Int, unshaded: Boolean = false, geckoBlockLighting: Boolean = false, reconstructableScale: Boolean = true, transformIndex: Int = 0, faceNormal: FloatArray? = null, vertexId: Int = 0, faceBase: Int = 0, view: FloatArray = floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,0f, 0f,0f,0f,1f)): Float {
        require(normal.size == 3 && transform.size == 16 && view.size == 16 && mask in 0..7 && transformIndex in 0..63 && (faceNormal == null || faceNormal.size == 3 && faceNormal.all(Float::isFinite)))
        val slot = vertexId / 4 - faceBase
        require(vertexId >= 0 && faceBase >= 0 && slot in 0 until 1024)
        val previousProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val previousFeedback = glGetInteger(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING)
        val previousFeedbackBase = glGetIntegeri(GL_TRANSFORM_FEEDBACK_BUFFER_BINDING, 0)
        val previousUniform = glGetInteger(GL_UNIFORM_BUFFER_BINDING)
        val previousUniformBase = glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, 0)
        val previousFaceBase = glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, 1)
        try {
            glUseProgram(program); glBindVertexArray(vao)
            glVertexAttrib3f(6, normal[0], normal[1], normal[2])
            glUniform1ui(glGetUniformLocation(program, "probePacked"), (mask shl 27) or (transformIndex shl 12))
            glUniform1i(glGetUniformLocation(program, "uSkeletalUnshaded"), if (unshaded) 1 else 0)
            glUniform1i(glGetUniformLocation(program, "uGeckoBlockLighting"), if (geckoBlockLighting) 1 else 0)
            glUniform1i(glGetUniformLocation(program, "uGeckoUseFaceNormals"), if (faceNormal != null) 1 else 0)
            glUniform1i(glGetUniformLocation(program, "uGeckoFaceNormalBase"), faceBase)
            glUniform1ui(glGetUniformLocation(program, "uGeckoReconstructableScaleLow"), if (reconstructableScale && transformIndex < 32) 1 shl transformIndex else 0)
            glUniform1ui(glGetUniformLocation(program, "uGeckoReconstructableScaleHigh"), if (reconstructableScale && transformIndex >= 32) 1 shl (transformIndex - 32) else 0)
            glUniformMatrix4fv(glGetUniformLocation(program, "uGeckoViewMatrix"), false,
                BufferUtils.createFloatBuffer(16).put(view).flip())
            glBindBuffer(GL_UNIFORM_BUFFER, transforms)
            val transformData = BufferUtils.createFloatBuffer(64 * 16)
            transformData.position(transformIndex * 16); transformData.put(transform); transformData.position(0)
            glBufferData(GL_UNIFORM_BUFFER, transformData, GL_STREAM_DRAW)
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, transforms)
            glBindBuffer(GL_UNIFORM_BUFFER, faceNormals)
            val faceData = BufferUtils.createFloatBuffer(1024 * 4)
            if (faceNormal != null) faceData.put(slot * 4, faceNormal[0]).put(slot * 4 + 1, faceNormal[1]).put(slot * 4 + 2, faceNormal[2])
            glBufferData(GL_UNIFORM_BUFFER, faceData, GL_STREAM_DRAW)
            glBindBufferBase(GL_UNIFORM_BUFFER, 1, faceNormals)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, output); glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 16L, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, output); glEnable(GL_RASTERIZER_DISCARD)
            try {
                glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, vertexId, 1); glEndTransformFeedback()
                val values = BufferUtils.createFloatBuffer(4); glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, values)
                return values.get(0).also { require(it.isFinite()) }
            } finally { glDisable(GL_RASTERIZER_DISCARD) }
        } finally {
            glBindBufferBase(GL_UNIFORM_BUFFER, 1, previousFaceBase)
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, previousUniformBase); glBindBuffer(GL_UNIFORM_BUFFER, previousUniform)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, previousFeedbackBase); glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, previousFeedback)
            glBindVertexArray(previousVao); glUseProgram(previousProgram)
        }
    }
    override fun close() { glDeleteBuffers(faceNormals); glDeleteBuffers(transforms); glDeleteBuffers(output); glDeleteVertexArrays(vao); glDeleteProgram(program); glDeleteShader(shader) }
}
