/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.shader.pipeline

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL41.*
import org.lwjgl.system.MemoryUtil.NULL
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenGlIrisShadowParityTest {
    @Test
    fun `exact Bliss terrain and retained casters produce identical clip coordinates`() {
        assumeTrue(System.getenv("MINOSOFT_OPENGL_IRIS_TARGETS_TEST") == "true")
        val archive = System.getenv("MINOSOFT_BLISS_TEST_PACK")
        assumeTrue(!archive.isNullOrBlank())
        val plan = IrisShaderPackPlanner.plan(
            Path.of(requireNotNull(archive)),
            dimension = ResourceLocation.of("minecraft:overworld"),
            preprocessorDefines = IrisShaderPackPlanner.standardEnvironmentDefines(12004, perBufferBlending = true, distantHorizons = true),
        )
        val source = plan.programs.single { it.name == "shadow" }.vertex
        check(glfwInit())
        var window = NULL
        try {
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
            window = glfwCreateWindow(16, 16, "Shadow projection parity", NULL, NULL)
            check(window != NULL)
            glfwMakeContextCurrent(window)
            GL.createCapabilities()
            compareCasters(source, plan.preprocessorDefines)
            verifyMaskSampling()
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            glfwTerminate()
        }
    }

    @Test
    fun `skeletal shadow bridge applies flat normal correction after transform`() {
        assumeTrue(System.getenv("MINOSOFT_OPENGL_IRIS_TARGETS_TEST") == "true")
        check(glfwInit())
        var window = NULL
        try {
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
            window = glfwCreateWindow(16, 16, "Flat normal shadow bridge", NULL, NULL)
            check(window != NULL)
            glfwMakeContextCurrent(window); GL.createCapabilities()
            val source = """
                #version 330 core
                vec2 minosoftMaterialLogicalUv(vec2 uv, uint layer) { return uv; }
                ${IrisShadowVertexInputs.SOURCE}
                out vec3 capturedNormal;
                void main() {
                    minosoftPrepareShadowInputs();
                    capturedNormal = vaNormal;
                    gl_Position = vec4(0.0);
                }
            """.trimIndent()
            val buffer = glGenBuffers()
            val skeletalBuffer = glGenBuffers()
            val vao = glGenVertexArrays()
            try {
                glBindVertexArray(vao)
                glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, buffer)
                glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 12L, GL_STREAM_READ)
                glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, buffer)
                glBindBuffer(GL_UNIFORM_BUFFER, skeletalBuffer)
                glBufferData(GL_UNIFORM_BUFFER, 128L * 64L, GL_DYNAMIC_DRAW)
                glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f))
                glBindBufferBase(GL_UNIFORM_BUFFER, 0, skeletalBuffer)
                glVertexAttrib4f(5, 1f, 0f, 0f, 1f)
                glVertexAttrib3f(6, 0f, 1f, 0f)
                glEnable(GL_RASTERIZER_DISCARD)
                for (state in listOf("SKELETAL_TINTED", "SKELETAL_LIGHTMAP", "PLAYER")) {
                    val shader = program(source, mapOf("MINOSOFT_STATE_ABI_$state" to ""), "capturedNormal")
                    try {
                        glUseProgram(shader)
                        val index = glGetUniformBlockIndex(shader, "uSkeletalBuffer")
                        check(index != GL_INVALID_INDEX)
                        glUniformBlockBinding(shader, index, 0)
                        fun sample(mask: Int): FloatArray {
                            glVertexAttrib1f(2, Float.fromBits(0xF88 or (mask shl 27)))
                            glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, 0, 1); glEndTransformFeedback()
                            return FloatArray(3).also { glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, it) }
                        }
                        val negative = sample(0)
                        val corrected = sample(2)
                        assertEquals(-1f, negative[1], 0.00001f, "$state negative control")
                        assertEquals(1f, corrected[1], 0.00001f, "$state corrected")
                        assertEquals(0f, corrected[0], 0.00001f)
                        assertEquals(0f, corrected[2], 0.00001f)
                        if (state != "PLAYER") {
                            glBindBuffer(GL_UNIFORM_BUFFER, skeletalBuffer)
                            glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(2f, 0f, 0f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
                            glVertexAttrib3f(6, 0.70710677f, 0.70710677f, 0f)
                            val scaled = sample(0)
                            val length = kotlin.math.sqrt(17f)
                            assertEquals(1f / length, scaled[0], 0.00001f, "$state inverse-scale normal X")
                            assertEquals(4f / length, scaled[1], 0.00001f, "$state inverse-scale normal Y")
                            glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(-2f, 0f, 0f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
                            val reflected = sample(0)
                            assertEquals(-1f / length, reflected[0], 0.00001f, "$state reflected normal X")
                            assertEquals(4f / length, reflected[1], 0.00001f, "$state reflected normal Y")
                            glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(2f, 0f, 0f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
                            for (factor in listOf(1e25f, 1e-25f)) {
                                glVertexAttrib3f(6, 0.70710677f * factor, 0.70710677f * factor, 0f)
                                val extreme = sample(0)
                                assertEquals(1f / length, extreme[0], 0.00001f, "$state normal X at scale $factor")
                                assertEquals(4f / length, extreme[1], 0.00001f, "$state normal Y at scale $factor")
                            }
                            glVertexAttrib3f(6, 0.70710677f, 0.70710677f, 0f)
                            for (factor in listOf(1e20f, 1e-20f)) {
                                glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(2f * factor, 0f, 0f, 0f, 0f, 0.5f * factor, 0f, 0f, 0f, 0f, factor, 0f, 0f, 0f, 0f, 1f))
                                for (normalScale in listOf(1f, 1e25f, 1e-25f)) {
                                    glVertexAttrib3f(6, 0.70710677f * normalScale, 0.70710677f * normalScale, 0f)
                                    val extremeMatrix = sample(0)
                                    assertTrue(extremeMatrix.all(Float::isFinite), "$state non-finite normal for matrix scale $factor and normal scale $normalScale")
                                    assertEquals(1f / length, extremeMatrix[0], 0.00001f, "$state normal X for matrix scale $factor")
                                    assertEquals(4f / length, extremeMatrix[1], 0.00001f, "$state normal Y for matrix scale $factor")
                                }
                            }
                            // Rescaling a highly anisotropic matrix can underflow
                            // its determinant even when the original is invertible.
                            glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(1e20f, 0f, 0f, 0f, 0f, 1e-10f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
                            glVertexAttrib3f(6, 0.70710677f, 0.70710677f, 0f)
                            val anisotropic = sample(0)
                            assertTrue(anisotropic.all(Float::isFinite), "$state non-finite anisotropic normal")
                            assertEquals(0f, anisotropic[0], 0.00001f, "$state anisotropic normal X")
                            assertEquals(1f, anisotropic[1], 0.00001f, "$state anisotropic normal Y")
                            // Singular transforms take the production shade.glsl fallback.
                            // Check both a surviving normal and one collapsed to zero.
                            for (axis in 0..2) {
                                val scale = FloatArray(3) { if (it == axis) 0f else 1f }
                                glBindBuffer(GL_UNIFORM_BUFFER, skeletalBuffer)
                                glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(scale[0], 0f, 0f, 0f, 0f, scale[1], 0f, 0f, 0f, 0f, scale[2], 0f, 0f, 0f, 0f, 1f))
                                val survivingAxis = (axis + 1) % 3
                                val surviving = FloatArray(3) { if (it == survivingAxis) 1f else 0f }
                                glVertexAttrib3f(6, surviving[0], surviving[1], surviving[2])
                                val survived = sample(0)
                                for (i in 0..2) assertEquals(surviving[i], survived[i], 0.00001f, "$state zero scale axis $axis surviving normal $i")
                                val collapsed = FloatArray(3) { if (it == axis) 1f else 0f }
                                glVertexAttrib3f(6, collapsed[0], collapsed[1], collapsed[2])
                                val result = sample(0)
                                for (i in 0..2) assertEquals(0f, result[i], 0.00001f, "$state zero scale axis $axis collapsed normal $i")
                            }
                            glBindBuffer(GL_UNIFORM_BUFFER, skeletalBuffer)
                            glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f))
                            glVertexAttrib3f(6, 0.57735026f, 0.57735026f, 0.57735026f)
                            for (value in sample(0)) assertEquals(0f, value, 0.00001f, "$state fully collapsed normal")
                            glBindBuffer(GL_UNIFORM_BUFFER, skeletalBuffer)
                            glBufferSubData(GL_UNIFORM_BUFFER, 0L, floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f))
                            glVertexAttrib3f(6, 0f, 1f, 0f)
                        }
                    } finally { glDeleteProgram(shader) }
                }
                assertEquals(GL_NO_ERROR, glGetError())
            } finally {
                glDisable(GL_RASTERIZER_DISCARD); glUseProgram(0)
                glDeleteBuffers(buffer); glDeleteBuffers(skeletalBuffer); glDeleteVertexArrays(vao)
            }
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            glfwTerminate()
        }
    }

    private fun verifyMaskSampling() {
        val input = """
            #version 330 core
            uniform sampler2DArray uTextures[16];
            uniform vec2 testUv;
            uint minosoftSceneTextureArray = 4u;
            float minosoftSceneTextureLayer = 0.0;
            vec4 minosoftSampleSceneTexture(vec2 uv, float bias) { return vec4(1.0); }
            out vec4 sampled;
            void main() { sampled = minosoftSampleSceneTexture(testUv, 10.0); gl_Position = vec4(0.0); }
        """.trimIndent()
        val source = IrisLegacyShaderTransformer.specializeTextureArrays(IrisShadowMaskSampling.transform(input), listOf(4), listOf(4))
        val shader = program(source, emptyMap(), "sampled")
        val texture = glGenTextures()
        val buffer = glGenBuffers()
        val vao = glGenVertexArrays()
        try {
            glBindVertexArray(vao)
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D_ARRAY, texture)
            val pixels = org.lwjgl.BufferUtils.createByteBuffer(4 * 12 * 4)
            for (y in 0 until 12) for (x in 0 until 4) {
                val companion = y >= 4
                pixels.put(if (companion) 255.toByte() else 0)
                pixels.put(0).put(0)
                pixels.put(if (companion) 255.toByte() else if (x in 1..2 && y in 1..2) 128.toByte() else 0)
            }
            pixels.flip()
            glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 4, 12, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glGenerateMipmap(GL_TEXTURE_2D_ARRAY)
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, buffer)
            glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 16L, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, buffer)
            glUseProgram(shader)
            glEnable(GL_RASTERIZER_DISCARD)
            for ((x, y) in listOf(0.5f to 0.5f, -1.75f to 0.5f, 1.75f to 0.5f, 0.5f to -1.75f, 0.5f to 1.75f)) {
                glUniform2f(glGetUniformLocation(shader, "testUv"), x, y)
                glBeginTransformFeedback(GL_POINTS)
                glDrawArrays(GL_POINTS, 0, 1)
                glEndTransformFeedback()
                val rgba = FloatArray(4)
                glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, rgba)
                for (channel in 0..2) assertEquals(0.0f, rgba[channel], 0.00001f)
                assertEquals(if (x == 0.5f && y == 0.5f) 128f / 255f else 0f, rgba[3], 0.00001f, "mask ($x,$y)")
            }
            assertEquals(GL_NO_ERROR, glGetError())
        } finally {
            glDisable(GL_RASTERIZER_DISCARD)
            glUseProgram(0)
            glDeleteTextures(texture)
            glDeleteBuffers(buffer)
            glDeleteVertexArrays(vao)
            glDeleteProgram(shader)
        }
    }

    private fun compareCasters(source: String, defines: Map<String, String>) {
        val terrain = program(source, defines)
        val casters = mutableListOf<Pair<String, Int>>()
        var skeletalBuffer = 0
        var buffer = 0
        var vao = 0
        try {
            for (state in listOf("BLOCK", "FLASHING_BLOCK", "ENTITY_FLAME", "SKELETAL_TINTED", "SKELETAL_LIGHTMAP", "PLAYER")) {
                casters += state to program(source, defines + ("MINOSOFT_STATE_ABI_$state" to ""))
            }
            skeletalBuffer = glGenBuffers()
            glBindBuffer(GL_UNIFORM_BUFFER, skeletalBuffer)
            glBufferData(GL_UNIFORM_BUFFER, 128L * 64L, GL_DYNAMIC_DRAW)
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, skeletalBuffer)
            for ((_, caster) in casters) {
                val index = glGetUniformBlockIndex(caster, "uSkeletalBuffer")
                if (index != GL_INVALID_INDEX) glUniformBlockBinding(caster, index, 0)
            }
            vao = glGenVertexArrays()
            glBindVertexArray(vao)
            buffer = glGenBuffers()
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, buffer)
            glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 16L, GL_STREAM_READ)
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, buffer)
            glEnable(GL_RASTERIZER_DISCARD)
            // Block normal and terrain normal; no plant/material displacement.
            glVertexAttrib3f(5, 0.0f, 1.0f, 0.0f)
            glVertexAttrib3f(7, 0.0f, 1.0f, 0.0f)
            glVertexAttrib2f(4, -1.0f, 0.0f)
            for (translation in listOf(0.0f, 0.25f, -16.0f)) {
                for (x in listOf(0.1f, 0.5f, 0.9f)) for (z in listOf(-0.7f, 0.2f)) {
                    glVertexAttrib2f(4, -1.0f, 0.0f)
                    val expected = capture(terrain, buffer, skeletalBuffer, x, z, 0.0f)
                    for ((state, caster) in casters) {
                        val skeletal = state.startsWith("SKELETAL") || state == "PLAYER"
                        glVertexAttrib1f(2, if (skeletal) Float.fromBits(0xF88) else 0.0f)
                        glVertexAttrib3f(4, 0.0f, 1.0f, 0.0f)
                        val actual = capture(caster, buffer, skeletalBuffer, x - translation, z, translation)
                        for (component in 0..3) {
                            assertTrue(actual[component].isFinite())
                            assertEquals(expected[component], actual[component], 0.00001f, "$state x=$x z=$z translation=$translation component=$component")
                        }
                        // Independently check the pack's depth compression as well as parity.
                        assertEquals(z / 6.0f, actual[2], 0.00001f)
                    }
                }
            }
            assertEquals(GL_NO_ERROR, glGetError())
        } finally {
            glDisable(GL_RASTERIZER_DISCARD)
            glUseProgram(0)
            if (buffer != 0) glDeleteBuffers(buffer)
            if (vao != 0) glDeleteVertexArrays(vao)
            if (skeletalBuffer != 0) glDeleteBuffers(skeletalBuffer)
            casters.forEach { (_, caster) -> glDeleteProgram(caster) }
            glDeleteProgram(terrain)
        }
    }

    private fun capture(program: Int, buffer: Int, skeletalBuffer: Int, x: Float, z: Float, translation: Float): FloatArray {
        glUseProgram(program)
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        for (name in listOf("shadowProjection", "shadowModelView", "minosoftPlayerShadowModelView", "minosoftPlayerShadowModelViewInverse", "gbufferModelView", "minosoftPlayerModelView", "minosoftPlayerModelViewInverse")) {
            glUniformMatrix4fv(glGetUniformLocation(program, name), false, identity)
        }
        identity[12] = translation
        glBindBuffer(GL_UNIFORM_BUFFER, skeletalBuffer)
        glBufferSubData(GL_UNIFORM_BUFFER, 0L, identity)
        glUniformMatrix4fv(glGetUniformLocation(program, "uMatrix"), false, identity)
        glVertexAttrib3f(0, x, 0.0f, z)
        glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, buffer)
        glBeginTransformFeedback(GL_POINTS)
        glDrawArrays(GL_POINTS, 0, 1)
        glEndTransformFeedback()
        return FloatArray(4).also { glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, it) }
    }

    private fun program(source: String, defines: Map<String, String>, varying: String = "gl_Position"): Int {
        val specialized = IrisLegacyShaderTransformer.specializeTextureArrays(source, listOf(0), listOf(0))
        val expanded = expandIncludes(specialized)
        val declarations = (defines + ("TRANSFORMS" to "128")).entries.joinToString("\n") { "#define ${it.key} ${it.value}" }
        val glsl = expanded.replaceFirst("#version 330 core", "#version 330 core\n$declarations")
        val shader = glCreateShader(GL_VERTEX_SHADER)
        val program = glCreateProgram()
        try {
            glShaderSource(shader, glsl)
            glCompileShader(shader)
            check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
            glAttachShader(program, shader)
            glTransformFeedbackVaryings(program, arrayOf(varying), GL_INTERLEAVED_ATTRIBS)
            glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            return program
        } catch (error: Throwable) {
            glDeleteProgram(program)
            throw error
        } finally {
            glDeleteShader(shader)
        }
    }

    private fun expandIncludes(source: String): String = Regex("""(?m)^\s*#include "minosoft:([^"]+)"\s*$""").replace(source) {
        expandIncludes(Files.readString(Path.of("src/main/resources/assets/minosoft/rendering/shader/includes/${it.groupValues[1]}.glsl")))
    }
}
