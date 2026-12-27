/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.minosoft.test.ITUtil.skipWithout
import de.bixilon.minosoft.util.json.Jackson
import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL15.*
import org.lwjgl.opengl.GL20.*
import org.lwjgl.opengl.GL30.*
import org.lwjgl.system.MemoryUtil.NULL
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.math.abs

/** Isolated solid-color replay of the wave face, using captured GPU clip positions. */
class GeckoWaveCoverageReplayTest {
    @Test
    fun replay() {
        skipWithout("gecko.waveOutput")
        val gamePath = Path.of(requireNotNull(System.getProperty("gecko.waveGame")))
        val nativePath = Path.of(requireNotNull(System.getProperty("gecko.waveNative")))
        val output = Path.of(requireNotNull(System.getProperty("gecko.waveOutput")))
        require(!Files.exists(output))
        val gameBytes = Files.readAllBytes(gamePath); val nativeBytes = Files.readAllBytes(nativePath)
        fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val game = Jackson.MAPPER.readTree(gameBytes); val native = Jackson.MAPPER.readTree(nativeBytes)
        val width = game["pixels"]["width"].asInt(); val height = game["pixels"]["height"].asInt()
        require(width in 256..4096 && height in 256..4096 && (width - 256) % 2 == 0 && (height - 256) % 2 == 0)
        val gameWave = game["matchedView"]["gameWaveUv"]
        val gameVertices = gameWave["vertices"]; val gameClips = gameWave["clips"]
        val nativeQuad = native["isolatedQuadDifferences"].single { it["upstreamQuad"].asInt() == 1 }["nativeQuad"].asInt()
        val nativeVertices = native["isolatedVertexProbes"].filter { it["nativeQuad"].asInt() == nativeQuad }
        val referencePath = nativePath.parent.resolve("reference-vertices.json"); val referenceBytes = Files.readAllBytes(referencePath)
        require(hash(referenceBytes) == native["referenceVerticesSha256"].asText() && hash(referenceBytes) == game["matchedView"]["referenceVerticesSha256"].asText())
        val reference = Jackson.MAPPER.readTree(referenceBytes)["frames"]["clip-2-sample-2.png"]
        require(gameVertices.size() == 4 && gameClips.size() == 4 && nativeVertices.size == 4)
        fun clipData(nativeMode: Boolean): FloatArray {
            val result = FloatArray(16); val seen = mutableSetOf<Int>()
            for (i in 0..3) {
                val g = gameVertices[i]
                val candidates = (0..3).filter { j -> abs(g[3].asDouble() - reference[4 + j][3].asDouble()) <= 1e-7 && abs(g[4].asDouble() - reference[4 + j][4].asDouble()) <= 1e-7 }
                require(candidates.size == 1 && seen.add(candidates.single()))
                val probe = nativeVertices.single { it["upstreamVertex"].asInt() == candidates.single() }
                val clip = if (nativeMode) probe["gpuWorldAndClip"].drop(4) else gameClips[i].toList()
                require(clip.size == 4)
                for (j in 0..3) result[i * 4 + j] = clip[j].floatValue()
            }
            require(result.all(Float::isFinite) && (0..3).all { result[it * 4 + 3] != 0f })
            return result
        }
        check(glfwInit()); glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE); glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
        val window = glfwCreateWindow(256, 256, "Gecko wave coverage replay", NULL, NULL)
        if (window == NULL) { glfwTerminate(); error("Could not create wave replay window") }
        try {
            glfwMakeContextCurrent(window); GL.createCapabilities()
            val vertex = shader(GL_VERTEX_SHADER, "#version 330 core\nlayout(location=0) in vec4 p; void main(){gl_Position=p;}")
            val fragment = shader(GL_FRAGMENT_SHADER, "#version 330 core\nout vec4 result; void main(){result=vec4(1,0,0,1);}")
            val program = glCreateProgram(); glAttachShader(program, vertex); glAttachShader(program, fragment); glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            val vao = glGenVertexArrays(); val buffer = glGenBuffers(); val framebuffer = glGenFramebuffers()
            val color = glGenTextures(); val depth = glGenRenderbuffers()
            try {
                glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, buffer)
                glVertexAttribPointer(0, 4, GL_FLOAT, false, 0, 0L); glEnableVertexAttribArray(0)
                glBindFramebuffer(GL_FRAMEBUFFER, framebuffer); glBindTexture(GL_TEXTURE_2D, color)
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0)
                glBindRenderbuffer(GL_RENDERBUFFER, depth); glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT32F, width, height)
                glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth)
                check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
                glUseProgram(program); glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL); glDepthMask(true)
                glDisable(GL_BLEND); glDisable(GL_CULL_FACE); glDisable(GL_SCISSOR_TEST)
                glViewport(0, 0, width, height); glClearColor(0f, 0f, 0f, 0f); glClearDepth(1.0)
                fun draw(input: FloatArray): List<Boolean> {
                    glBufferData(GL_ARRAY_BUFFER, BufferUtils.createFloatBuffer(16).put(input).flip(), GL_STATIC_DRAW)
                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); glDrawArrays(GL_TRIANGLE_FAN, 0, 4)
                    return listOf(94, 95, 96).map { x ->
                        val pixel = BufferUtils.createByteBuffer(4)
                        glReadPixels((width - 256) / 2 + x, (height - 256) / 2 + 256 - 1 - 187, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel)
                        (pixel[3].toInt() and 255) != 0
                    }
                }
                val gameClip = clipData(false); val nativeClip = clipData(true)
                val gameCoverage = draw(gameClip); val nativeCoverage = draw(nativeClip)
                val shifted = gameClip.copyOf(); for (i in 0..3) shifted[i * 4] += 4f * shifted[i * 4 + 3]
                check(draw(shifted).none { it }) { "Offscreen negative control was visible" }
                check(gameCoverage[0] && nativeCoverage[0]) { "Neighboring positive control not covered" }
                val repository = Path.of(requireNotNull(System.getProperty("gecko.waveRepository")))
                val source = repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko")
                val result = Jackson.MAPPER.createObjectNode().apply {
                    put("scope", "Captured wave clip coordinates, isolated triangle-fan solid-color replay; not original draw")
                    put("gameManifestSha256", hash(gameBytes)); put("nativeManifestSha256", hash(nativeBytes))
                    put("referenceVerticesSha256", hash(referenceBytes))
                    put("sourceSha256", hash(Files.readAllBytes(source.resolve("GeckoWaveCoverageReplayTest.kt"))))
                    put("rasterSourceSha256", hash(Files.readAllBytes(source.resolve("GeckoRasterStateProbe.kt"))))
                    put("negativeControlPassed", true); put("renderer", glGetString(GL_RENDERER)); put("version", glGetString(GL_VERSION))
                    putArray("pixels").apply { add(94); add(95); add(96) }
                    putArray("gameCoverage").apply { gameCoverage.forEach { add(it) } }
                    putArray("nativeCoverage").apply { nativeCoverage.forEach { add(it) } }
                    set<com.fasterxml.jackson.databind.node.ObjectNode>("raster", GeckoRasterStateProbe.capture())
                }
                require(Files.readAllBytes(gamePath).contentEquals(gameBytes) && Files.readAllBytes(nativePath).contentEquals(nativeBytes) && Files.readAllBytes(referencePath).contentEquals(referenceBytes))
                Files.writeString(output, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result))
            } finally {
                glDeleteRenderbuffers(depth); glDeleteTextures(color); glDeleteFramebuffers(framebuffer)
                glDeleteBuffers(buffer); glDeleteVertexArrays(vao); glDeleteProgram(program); glDeleteShader(vertex); glDeleteShader(fragment)
            }
        } finally { GL.setCapabilities(null); glfwDestroyWindow(window); glfwTerminate() }
    }

    private fun shader(type: Int, source: String): Int = glCreateShader(type).also {
        glShaderSource(it, source); glCompileShader(it)
        check(glGetShaderi(it, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(it) }
    }
}
