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

class OpenGlIrisLegacySkeletalTest {
    @Test
    fun `legacy fallback skeletal variants compile with production fog include`() {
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
            window = glfwCreateWindow(16, 16, "Legacy skeletal fog", NULL, NULL)
            check(window != NULL)
            glfwMakeContextCurrent(window)
            GL.createCapabilities()
            for (program in listOf("gbuffers_terrain", "gbuffers_textured", "gbuffers_textured_lit")) {
                val source = IrisLegacyShaderTransformer.transform(
                    program, ShaderProgramPhase.TERRAIN,
                    "#version 120\nvoid main() { gl_Position = ftransform(); }",
                    "#version 120\nvoid main() { gl_FragData[0] = vec4(1.0); }",
                ).vertex
                val expanded = expandIncludes(IrisLegacyShaderTransformer.specializeTextureArrays(source, listOf(0), listOf(0)))
                for (state in listOf("SKELETAL_TINTED", "SKELETAL_LIGHTMAP")) {
                    val specialized = expanded.replaceFirst(
                        "#version 330 core",
                        "#version 330 core\n#define SHADER_TYPE_VERTEX 1\n#define TRANSFORMS 128\n#define MINOSOFT_STATE_ABI_$state 1",
                    )
                    compile(specialized, expected = true)
                    // Reintroducing the former bridge-owned declaration must fail.
                    val duplicate = specialized + "\nuniform vec3 uCameraPosition;\n"
                    compile(duplicate, expected = false)
                }
            }
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            glfwTerminate()
        }
    }

    private fun compile(source: String, expected: Boolean) {
        val shader = glCreateShader(GL_VERTEX_SHADER)
        try {
            glShaderSource(shader, source)
            glCompileShader(shader)
            val success = glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE
            assertEquals(expected, success, glGetShaderInfoLog(shader))
            if (!expected) assertTrue(glGetShaderInfoLog(shader).contains("uCameraPosition"))
        } finally {
            glDeleteShader(shader)
        }
    }

    private fun expandIncludes(source: String): String = Regex("""(?m)^\s*#include "minosoft:([^"]+)"\s*$""").replace(source) {
        expandIncludes(Files.readString(Path.of("src/main/resources/assets/minosoft/rendering/shader/includes/${it.groupValues[1]}.glsl")))
    }
}
