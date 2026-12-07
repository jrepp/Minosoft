/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL20.*
import org.lwjgl.opengl.GL30.*
import org.lwjgl.system.MemoryUtil.NULL
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.math.abs

/** Direct pinned Minecraft eyes-fragment control, not a Minosoft parity test. */
class GeckoEyesShaderReferenceTest {
    @Test
    fun referenceFogAndColor() {
        val jar = System.getProperty("gecko.minecraftJar")?.let(Path::of) ?: throw SkipException("Pinned Minecraft jar not supplied")
        require(Files.isRegularFile(jar) && Files.size(jar) in 1..256L * 1024 * 1024)
        val hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)).joinToString("") { "%02x".format(it) }
        require(hash == "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21")
        val (fragment, fogInclude) = ZipFile(jar.toFile()).use { archive ->
            fun source(name: String): String {
                val entry = requireNotNull(archive.getEntry(name)); require(entry.size in 1..65536)
                return archive.getInputStream(entry).use { it.readNBytes(65537).decodeToString() }
            }
            val eyes = source("assets/minecraft/shaders/core/rendertype_eyes.fsh")
            val fog = source("assets/minecraft/shaders/include/fog.glsl")
            require(eyes.contains("#moj_import <fog.glsl>") && fog.startsWith("#version 150"))
            eyes.replace("#moj_import <fog.glsl>", fog.removePrefix("#version 150")) to fog.removePrefix("#version 150")
        }
        val vertex = """#version 150
            $fogInclude
            uniform float testDistance;
            uniform bool testUseShape;
            uniform int testShape;
            uniform vec3 testPosition;
            out float vertexDistance; out vec4 vertexColor; out vec2 texCoord0;
            void main() {
                vec2 p = vec2((gl_VertexID == 1 || gl_VertexID == 2) ? 1.0 : -1.0, gl_VertexID >= 2 ? 1.0 : -1.0);
                gl_Position = vec4(p, 0.0, 1.0);
                vertexDistance = testUseShape ? fog_distance(mat4(1.0), testPosition, testShape) : testDistance;
                vertexColor = vec4(0.5, 0.75, 0.25, 0.5); texCoord0 = vec2(0.5);
            }
        """.trimIndent()
        check(glfwInit()); glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE); glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
        val window = glfwCreateWindow(16, 16, "Gecko eyes reference", NULL, NULL)
        if (window == NULL) { glfwTerminate(); error("Could not create reference context") }
        try {
            glfwMakeContextCurrent(window); GL.createCapabilities()
            fun compile(type: Int, text: String): Int = glCreateShader(type).also {
                glShaderSource(it, text); glCompileShader(it); check(glGetShaderi(it, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(it) }
            }
            val vs = compile(GL_VERTEX_SHADER, vertex); val fs = compile(GL_FRAGMENT_SHADER, fragment)
            val program = glCreateProgram(); val vao = glGenVertexArrays(); val tex = glGenTextures(); val fbo = glGenFramebuffers(); val target = glGenTextures()
            try {
                glAttachShader(program, vs); glAttachShader(program, fs); glLinkProgram(program)
                check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
                glBindVertexArray(vao); glUseProgram(program)
                glBindTexture(GL_TEXTURE_2D, tex); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
                val texel = BufferUtils.createByteBuffer(4).put(128.toByte()).put(64.toByte()).put(192.toByte()).put(128.toByte()).flip()
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, texel)
                glBindFramebuffer(GL_FRAMEBUFFER, fbo); glBindTexture(GL_TEXTURE_2D, target)
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, 16, 16, 0, GL_RGBA, GL_FLOAT, 0L)
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, target, 0)
                check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
                glBindTexture(GL_TEXTURE_2D, tex); glUniform1i(glGetUniformLocation(program, "Sampler0"), 0)
                glUniform4f(glGetUniformLocation(program, "ColorModulator"), 0.8f, 0.5f, 0.6f, 0.75f)
                glUniform1f(glGetUniformLocation(program, "FogStart"), 2f); glUniform1f(glGetUniformLocation(program, "FogEnd"), 6f)
                glViewport(0, 0, 16, 16); glDisable(GL_BLEND); glDisable(GL_DEPTH_TEST)
                val values = listOf(128f / 255f * .5f * .8f, 64f / 255f * .75f * .5f, 192f / 255f * .25f * .6f, 128f / 255f * .5f * .75f)
                for ((distance, fade) in listOf(1f to 1f, 2f to 1f, 4f to .5f, 6f to 0f, 7f to 0f)) {
                    glUniform1f(glGetUniformLocation(program, "testDistance"), distance); glDrawArrays(GL_TRIANGLE_FAN, 0, 4)
                    val pixel = BufferUtils.createFloatBuffer(4); glReadPixels(8, 8, 1, 1, GL_RGBA, GL_FLOAT, pixel)
                    for (i in 0..3) check(abs(pixel[i] - values[i] * fade) < 0.0001f) { "Eyes reference distance $distance channel $i: ${pixel[i]} expected ${values[i] * fade}" }
                }
                // At (3,4,0), the pinned spherical and cylindrical distances
                // are 5 and 4. These have distinct fades in the same fog range.
                glUniform1i(glGetUniformLocation(program, "testUseShape"), 1)
                glUniform3f(glGetUniformLocation(program, "testPosition"), 3f, 4f, 0f)
                for ((shape, fade) in listOf(0 to .15625f, 1 to .5f)) {
                    glUniform1i(glGetUniformLocation(program, "testShape"), shape); glDrawArrays(GL_TRIANGLE_FAN, 0, 4)
                    val pixel = BufferUtils.createFloatBuffer(4); glReadPixels(8, 8, 1, 1, GL_RGBA, GL_FLOAT, pixel)
                    for (i in 0..3) check(abs(pixel[i] - values[i] * fade) < 0.0001f) { "Eyes reference shape $shape channel $i: ${pixel[i]} expected ${values[i] * fade}" }
                }
                println("Pinned Minecraft eyes fog shape reference: spherical distance 5, cylindrical distance 4")
            } finally {
                glDeleteTextures(tex); glDeleteTextures(target); glDeleteFramebuffers(fbo); glDeleteVertexArrays(vao)
                glDeleteProgram(program); glDeleteShader(vs); glDeleteShader(fs)
            }
        } finally { GL.setCapabilities(null); glfwDestroyWindow(window); glfwTerminate() }
    }
}
