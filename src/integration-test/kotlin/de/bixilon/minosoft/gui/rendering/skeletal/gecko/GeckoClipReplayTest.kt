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

/** Controlled replay of captured clip coordinates; it is not a production render. */
class GeckoClipReplayTest {
    @Test
    fun replay() {
        skipWithout("gecko.clipOutput")
        val gamePath = Path.of(requireNotNull(System.getProperty("gecko.clipGame")))
        val nativePath = Path.of(requireNotNull(System.getProperty("gecko.clipNative")))
        val output = Path.of(requireNotNull(System.getProperty("gecko.clipOutput")))
        require(!Files.exists(output))
        val gameBytes = Files.readAllBytes(gamePath); val nativeBytes = Files.readAllBytes(nativePath)
        val game = Jackson.MAPPER.readTree(gameBytes); val native = Jackson.MAPPER.readTree(nativeBytes)
        val state = game["matchedView"]["quadIsolation"]["gameVertexState"]
        val width = game["pixels"]["width"].asInt(); val height = game["pixels"]["height"].asInt()
        require(width in 256..4096 && height in 256..4096 && (width - 256) % 2 == 0 && (height - 256) % 2 == 0)
        val probes = native["experimentalGameDepth"]["vertexProbes"]
        require(probes.isArray && probes.size() == 8)
        val nativeVertices = probes.associateBy { it["referenceQuad"].asInt() to it["referenceVertex"].asInt() }
        val vertices = state["vertices"]
        require(vertices.isArray && vertices.size() == 8 && nativeVertices.size == 8)
        fun clips(nativeMode: Boolean): FloatArray {
            val values = FloatArray(32)
            val seen = mutableSetOf<Pair<Int, Int>>()
            for (v in vertices) {
                val quad = v["referenceQuad"].asInt(); val emission = v["gameEmissionVertex"].asInt()
                require(quad in listOf(7, 9) && emission in 0..3 && seen.add(quad to emission))
                val nativeVertex = requireNotNull(nativeVertices[quad to v["referenceVertex"].asInt()])
                val clip = if (nativeMode) nativeVertex["nativeClip"] else v["gameGpuClip"]
                val depth = nativeVertex["worldZGuiZClipZW"]
                require(clip.isArray && clip.size() == 4 && depth.isArray && depth.size() == 4)
                val offset = ((if (quad == 7) 0 else 4) + emission) * 4
                for (i in 0..3) values[offset + i] = (if (nativeMode && i >= 2) depth[i] else clip[i]).floatValue()
            }
            require(seen.size == 8 && values.all(Float::isFinite) && (0 until 8).all { values[it * 4 + 3] != 0f })
            return values
        }
        check(glfwInit())
        glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE); glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
        val window = glfwCreateWindow(256, 256, "Gecko clip replay", NULL, NULL)
        if (window == NULL) { glfwTerminate(); error("Could not create clip replay window") }
        try {
            glfwMakeContextCurrent(window); GL.createCapabilities()
            val vertex = shader(GL_VERTEX_SHADER, "#version 330 core\nlayout(location=0) in vec4 p; void main(){gl_Position=p;}")
            val fragment = shader(GL_FRAGMENT_SHADER, "#version 330 core\nuniform vec4 color; out vec4 result; void main(){result=color;}")
            val program = glCreateProgram(); glAttachShader(program, vertex); glAttachShader(program, fragment); glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            val vao = glGenVertexArrays(); val buffer = glGenBuffers()
            val framebuffer = glGenFramebuffers(); val color = glGenTextures(); val depth = glGenRenderbuffers()
            try {
                glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, buffer)
                glVertexAttribPointer(0, 4, GL_FLOAT, false, 0, 0L); glEnableVertexAttribArray(0)
                glBindFramebuffer(GL_FRAMEBUFFER, framebuffer); glBindTexture(GL_TEXTURE_2D, color)
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0)
                glBindRenderbuffer(GL_RENDERBUFFER, depth); glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT32F, width, height)
                glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth)
                check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
                glUseProgram(program); glEnable(GL_DEPTH_TEST); glDisable(GL_BLEND); glDisable(GL_CULL_FACE); glDisable(GL_SCISSOR_TEST)
                glDepthMask(true); glClearColor(0f, 0f, 0f, 1f); glClearDepth(1.0)
                val colorUniform = glGetUniformLocation(program, "color")
                fun sample(verticesIn: FloatArray, w: Int, h: Int, x: Int, y: Int, order: List<Int>, function: Int): Pair<String, Float> {
                    glViewport(0, 0, w, h); glDepthFunc(function)
                    glBufferData(GL_ARRAY_BUFFER, BufferUtils.createFloatBuffer(32).put(verticesIn).flip(), GL_STATIC_DRAW)
                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                    for (quad in order) {
                        if (quad == 0) glUniform4f(colorUniform, 1f, 0f, 0f, 1f) else glUniform4f(colorUniform, 0f, 1f, 0f, 1f)
                        glDrawArrays(GL_TRIANGLE_FAN, quad * 4, 4)
                    }
                    val rgba = BufferUtils.createByteBuffer(4); val z = BufferUtils.createFloatBuffer(1)
                    glReadPixels(x, h - 1 - y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba)
                    glReadPixels(x, h - 1 - y, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, z)
                    return (0..3).joinToString("") { "%02x".format(rgba[it].toInt() and 255) } to z[0]
                }
                val full = floatArrayOf(-1f,-1f,0f,1f, 1f,-1f,0f,1f, 1f,1f,0f,1f, -1f,1f,0f,1f).let { it + it }
                check(sample(full, 256, 256, 121, 55, listOf(0, 1), GL_LEQUAL).first == "00ff00ff")
                check(sample(full, 256, 256, 121, 55, listOf(1, 0), GL_LEQUAL).first == "ff0000ff")
                check(sample(full, 256, 256, 121, 55, listOf(0, 1), GL_LESS).first == "ff0000ff")
                val cases = listOf("quad7" to listOf(0), "quad9" to listOf(1), "forwardLequal" to listOf(0, 1),
                    "reverseLequal" to listOf(1, 0), "forwardLess" to listOf(0, 1), "reverseLess" to listOf(1, 0))
                val result = Jackson.MAPPER.createObjectNode()
                result.put("scope", "Clip replay with solid colors, triangle fans and float-depth framebuffer; separate probe, not original draw")
                fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                result.put("gameManifestSha256", hash(gameBytes)); result.put("nativeManifestSha256", hash(nativeBytes))
                val repository = Path.of(requireNotNull(System.getProperty("gecko.clipRepository")))
                val source = repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko")
                result.put("replaySourceSha256", hash(Files.readAllBytes(source.resolve("GeckoClipReplayTest.kt"))))
                result.put("rasterSourceSha256", hash(Files.readAllBytes(source.resolve("GeckoRasterStateProbe.kt"))))
                result.put("negativeControlsPassed", true)
                result.put("renderer", glGetString(GL_RENDERER)); result.put("version", glGetString(GL_VERSION))
                result.put("depthBits", glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE))
                result.put("depthType", glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE))
                val gameClip = clips(false); val nativeClip = clips(true)
                require((0 until 8).all { gameClip[it * 4 + 3] == nativeClip[it * 4 + 3] }) { "Hybrid replay requires identical clip W" }
                data class Variant(val label: String, val xyNative: Boolean, val depthNative: Boolean, val cropGame: Boolean = false, val fullNative: Boolean = false)
                for ((label, xyNative, depthNative, cropGame, fullNative) in listOf(Variant("game", false, false), Variant("native", true, true),
                    Variant("gameXYNativeDepth", false, true), Variant("nativeXYGameDepth", true, false),
                    Variant("gameCropGameDepth", true, false, true), Variant("gameCropNativeDepth", true, true, true),
                    Variant("nativeFullNativeDepth", false, true, fullNative = true), Variant("nativeFullGameDepth", false, false, fullNative = true))) {
                    val w = if (xyNative) 256 else width; val h = if (xyNative) 256 else height
                    val x = if (xyNative) 121 else (width - 256) / 2 + 121
                    val y = if (xyNative) 55 else (height - 256) / 2 + 55
                    val input = (if ((xyNative && !cropGame) || fullNative) nativeClip else gameClip).copyOf()
                    if (cropGame) for (i in 0 until 8) {
                        input[i * 4] *= width / 256f
                        input[i * 4 + 1] *= height / 256f
                    }
                    if (fullNative) for (i in 0 until 8) {
                        input[i * 4] *= 256f / width
                        input[i * 4 + 1] *= 256f / height
                    }
                    val zSource = if (depthNative) nativeClip else gameClip
                    for (i in 0 until 8) input[i * 4 + 2] = zSource[i * 4 + 2]
                    val rows = result.putObject(label)
                    for ((name, order) in cases) {
                        val sample = sample(input, w, h, x, y, order, if (name.endsWith("Less")) GL_LESS else GL_LEQUAL)
                        rows.putObject(name).apply { put("rgba", sample.first); put("depth", sample.second); put("depthBits", sample.second.toRawBits()) }
                    }
                    val shifted = input.copyOf(); for (i in 0 until 8) shifted[i * 4] += 4f * shifted[i * 4 + 3]
                    check(sample(shifted, w, h, x, y, listOf(0, 1), GL_LEQUAL).first == "000000ff")
                    rows.set<com.fasterxml.jackson.databind.node.ObjectNode>("raster", GeckoRasterStateProbe.capture())
                }
                require(Files.readAllBytes(gamePath).contentEquals(gameBytes) && Files.readAllBytes(nativePath).contentEquals(nativeBytes))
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
