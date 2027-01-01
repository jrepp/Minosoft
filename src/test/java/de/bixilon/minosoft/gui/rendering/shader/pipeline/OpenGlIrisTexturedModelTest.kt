/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.gui.rendering.shader.pipeline

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL41.*
import org.lwjgl.system.MemoryUtil.NULL
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compiles the owned reference pack itself; checks material alpha independently of planning metadata. */
class OpenGlIrisTexturedModelTest {
    @Test
    fun `reference model route preserves RGBA opacity and fog while flame stays independent`() {
        assumeTrue(System.getenv("MINOSOFT_OPENGL_IRIS_TARGETS_TEST") == "true", "Enable the real OpenGL fixture explicitly")
        val source = IrisShaderPackPlanner.plan(Path.of("src/integration-test/resources/render_substrate/iris-reference"))
            .programs.single { it.name == "gbuffers_entities" }
        check(glfwInit())
        var window = NULL
        try {
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
            window = glfwCreateWindow(16, 16, "Iris reference material fixture", NULL, NULL)
            check(window != NULL)
            glfwMakeContextCurrent(window)
            GL.createCapabilities()
            render(source)
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            glfwTerminate()
        }
    }

    private fun render(source: ShaderProgramSource) {
        val vao = glGenVertexArrays()
        val framebuffer = glGenFramebuffers()
        val color = glGenTextures()
        val texture = glGenTextures()
        try {
            glBindVertexArray(vao)
            glBindTexture(GL_TEXTURE_2D, color)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 16, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0)
            glDrawBuffer(GL_COLOR_ATTACHMENT0)
            glReadBuffer(GL_COLOR_ATTACHMENT0)
            assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER))
            glViewport(0, 0, 16, 16)
            glDisable(GL_BLEND)
            glDisable(GL_DEPTH_TEST)
            glPointSize(4f)
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D_ARRAY, texture)
            val white = BufferUtils.createByteBuffer(4).put(byteArrayOf(-1, -1, -1, -1)).flip()
            glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, white)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
            glVertexAttrib3f(0, 0f, 0f, 0f)
            glVertexAttrib2f(1, .5f, .5f)
            glVertexAttrib1f(2, 0f)
            glVertexAttrib1f(3, Float.fromBits(0x40C08080))
            for (state in listOf("TEXTURED_MODEL", "ENTITY_FLAME")) {
                val program = compile(source, state)
                try {
                    glUseProgram(program)
                    val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
                    for (name in listOf("uMatrix", "uViewProjectionMatrix")) {
                        glUniformMatrix4fv(glGetUniformLocation(program, name), false, identity)
                    }
                    glUniform1iv(glGetUniformLocation(program, "uTextures"), IntArray(16))
                    glUniform1ui(glGetUniformLocation(program, "uFogFlags"), 0)
                    if (state == "TEXTURED_MODEL") {
                        val opacity = glGetUniformLocation(program, "uOpacity")
                        assertTrue(opacity >= 0)
                        for ((value, expected) in listOf(0f to 0, .5f to 64, 1f to 128)) {
                            glUniform1f(opacity, value)
                            val rgba = sample()
                            channel(rgba[3], expected)
                            if (value > 0f) {
                                channel(rgba[0], 64); channel(rgba[1], 192); channel(rgba[2], 128)
                            } else assertEquals(listOf(0, 0, 0, 0), rgba)
                        }
                        glUniform1f(opacity, .5f)
                        glUniform3f(glGetUniformLocation(program, "uCameraPosition"), 100f, 0f, 0f)
                        glUniform1f(glGetUniformLocation(program, "uFogStart"), 0f)
                        glUniform1f(glGetUniformLocation(program, "uFogDistance"), 1f)
                        glUniform4f(glGetUniformLocation(program, "uFogColor"), .25f, .5f, .75f, 1f)
                        glUniform1ui(glGetUniformLocation(program, "uFogFlags"), 3)
                        val coloredFog = sample()
                        channel(coloredFog[0], 64); channel(coloredFog[1], 128); channel(coloredFog[2], 191)
                        channel(coloredFog[3], 64)
                        glUniform1ui(glGetUniformLocation(program, "uFogFlags"), 1)
                        channel(sample()[3], 0)
                    } else {
                        assertEquals(-1, glGetUniformLocation(program, "uOpacity"))
                        val rgba = sample()
                        channel(rgba[0], 192); channel(rgba[1], 128); channel(rgba[2], 128); channel(rgba[3], 255)
                    }
                    assertEquals(GL_NO_ERROR, glGetError())
                } finally { glUseProgram(0); glDeleteProgram(program) }
            }
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
            glDeleteTextures(texture)
            glDeleteTextures(color)
            glDeleteFramebuffers(framebuffer)
            glDeleteVertexArrays(vao)
        }
    }

    private fun sample(): List<Int> {
        glClearColor(0f, 0f, 0f, 0f)
        glClear(GL_COLOR_BUFFER_BIT)
        glDrawArrays(GL_POINTS, 0, 1)
        glFinish()
        val pixel = BufferUtils.createByteBuffer(4)
        glReadPixels(8, 8, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel)
        return (0..3).map { pixel.get(it).toInt() and 255 }
    }

    private fun channel(actual: Int, expected: Int) = assertTrue(actual in expected - 1..expected + 1, "Expected $expected ±1, got $actual")

    private fun compile(source: ShaderProgramSource, state: String): Int {
        val program = glCreateProgram()
        val shaders = mutableListOf<Int>()
        try {
            for ((type, code) in listOf(GL_VERTEX_SHADER to source.vertex, GL_FRAGMENT_SHADER to source.fragment)) {
                val shader = glCreateShader(type).also(shaders::add)
                val stage = if (type == GL_VERTEX_SHADER) "VERTEX" else "FRAGMENT"
                val expanded = expand(code, 0).replaceFirst("#version 330 core",
                    "#version 330 core\n#define MINOSOFT_STATE_ABI_$state\n#define SHADER_TYPE_$stage")
                glShaderSource(shader, expanded)
                glCompileShader(shader)
                check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
                glAttachShader(program, shader)
            }
            glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            return program
        } catch (failure: Throwable) {
            glDeleteProgram(program)
            throw failure
        } finally { shaders.forEach(::glDeleteShader) }
    }

    private fun expand(source: String, depth: Int): String {
        require(depth < 16 && source.length <= 1024 * 1024)
        val expanded = Regex("""(?m)^\s*#include "minosoft:([A-Za-z0-9_/-]+)"\s*$""").replace(source) {
            expand(Files.readString(Path.of("src/main/resources/assets/minosoft/rendering/shader/includes/${it.groupValues[1]}.glsl")), depth + 1)
        }
        require(expanded.length <= 1024 * 1024)
        return expanded
    }
}
