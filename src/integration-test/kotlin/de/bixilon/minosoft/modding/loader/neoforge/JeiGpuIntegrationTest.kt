/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes.JeiReplay
import de.bixilon.minosoft.gui.rendering.gui.mesh.GuiMeshCache
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureLoader
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureRenderData
import de.bixilon.minosoft.modding.api.recipe.JeiResourceRenderers
import de.bixilon.minosoft.modding.api.recipe.RecipeResource
import de.bixilon.minosoft.modding.api.recipe.ResourceQuantity
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL15.*
import org.lwjgl.opengl.GL20.*
import org.lwjgl.opengl.GL30.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.math.abs

class JeiGpuIntegrationTest {
    @Test
    fun mappedChemicalThroughNativeMesh() {
        if (System.getenv("MINOSOFT_JEI_GPU") != "1") throw SkipException("Enable isolated OpenGL replay")
        val jar = Path.of(requireNotNull(System.getenv("MINOSOFT_MEKANISM_REFERENCE")))
        val catalog = RemoteRegistryCatalogReader.read(Path.of(requireNotNull(System.getenv("MINOSOFT_REFERENCE_CATALOG"))))
        val oxygen = ResourceQuantity(RecipeResource(ResourceLocation.of("mekanism:gas"), ResourceLocation.of("mekanism:oxygen")), 500)
        check(JeiResourceRenderers.draw(oxygen) == null)
        val vertices = MekanismJei.register(jar, catalog).use {
            val frame = requireNotNull(JeiResourceRenderers.draw(oxygen))
            val lines = requireNotNull(JeiResourceRenderers.tooltip(oxygen, true))
            check(lines.any { it.contains("mekanism:oxygen") })
            check(frame.commands.single().y == 8f)
            val gui = GuiRenderTestUtil.create()
            val texture = gui.context.textures.static.create(ResourceLocation.of("mekanism:textures/liquid/liquid.png"), false, DummyTextureLoader)
            texture.load(gui.context)
            texture.renderData = DummyTextureRenderData
            val cache = GuiMeshCache(gui.context, Vec2f(8f))
            check(JeiReplay(gui, cache, null).paint(frame, Vec2f.EMPTY, Vec2f(16f)))
            check(cache.data.size == 24)
            FloatArray(cache.data.size) { cache.data[it] }
        }
        check(JeiResourceRenderers.draw(oxygen) == null)
        val image = ZipFile(jar.toFile()).use { archive ->
            val entry = requireNotNull(archive.getEntry("assets/mekanism/textures/liquid/liquid.png"))
            archive.getInputStream(entry).use { ImageIO.read(it) }
        }
        val pixels = IntArray(256) { image.getRGB(it % 16, it / 16) }
        check(glfwInit())
        try {
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
            val window = glfwCreateWindow(16, 16, "JEI native mesh", 0L, 0L)
            check(window != 0L)
            try {
                glfwMakeContextCurrent(window)
                GL.createCapabilities()
                draw(vertices, pixels)
            } finally {
                GL.setCapabilities(null)
                glfwDestroyWindow(window)
            }
        } finally { glfwTerminate() }
    }

    private fun draw(vertices: FloatArray, pixels: IntArray) {
        val program = glCreateProgram()
        val vao = glGenVertexArrays()
        val buffer = glGenBuffers()
        val fbo = glGenFramebuffers()
        val source = glGenTextures()
        val target = glGenTextures()
        try {
            fun shader(type: Int, body: String) {
                val shader = glCreateShader(type)
                try {
                    glShaderSource(shader, "#version 330 core\n" + body)
                    glCompileShader(shader)
                    check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
                    glAttachShader(program, shader)
                } finally { glDeleteShader(shader) }
            }
            shader(GL_VERTEX_SHADER, """
                layout(location=0) in vec4 vertex;
                layout(location=1) in uint tint;
                out vec4 color;
                out vec2 uv;
                void main() {
                    gl_Position=vec4(vertex.xy,0,1);
                    uv=vertex.zw;
                    color=vec4(tint>>24,(tint>>16)&255u,(tint>>8)&255u,tint&255u)/255.0;
                }
            """)
            shader(GL_FRAGMENT_SHADER, """
                uniform sampler2D sprite;
                in vec2 uv;
                in vec4 color;
                out vec4 result;
                void main() { result=texture(sprite,uv)*color; }
            """)
            glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            glUseProgram(program)
            glBindVertexArray(vao)
            glBindBuffer(GL_ARRAY_BUFFER, buffer)
            glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW)
            glEnableVertexAttribArray(0)
            glVertexAttribPointer(0, 4, GL_FLOAT, false, 24, 0L)
            glEnableVertexAttribArray(1)
            glVertexAttribIPointer(1, 1, GL_UNSIGNED_INT, 24, 20L)
            glBindFramebuffer(GL_FRAMEBUFFER, fbo)
            glBindTexture(GL_TEXTURE_2D, target)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 16, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, target, 0)
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
            val sprite = BufferUtils.createByteBuffer(1024)
            val shifts = intArrayOf(16, 8, 0, 24)
            for (pixel in pixels) for (shift in shifts) sprite.put((pixel ushr shift).toByte())
            glBindTexture(GL_TEXTURE_2D, source)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 16, 0, GL_RGBA, GL_UNSIGNED_BYTE, sprite.flip())
            glViewport(0, 0, 16, 16)
            glClearColor(0f,0f,0f,0f)
            glClear(GL_COLOR_BUFFER_BIT)
            glDrawArrays(GL_TRIANGLE_FAN, 0, 4)
            val actual = BufferUtils.createByteBuffer(1024)
            glReadPixels(0, 0, 16, 16, GL_RGBA, GL_UNSIGNED_BYTE, actual)
            check(glGetError() == GL_NO_ERROR)
            val tint = intArrayOf(108,226,255,255)
            for (y in 0..15) for (x in 0..15) for (channel in 0..3) {
                val pixel = if (y >= 8) 0 else pixels[(15-y)*16+x]
                val expected = (pixel ushr shifts[channel] and 255) * tint[channel] / 255.0
                val found = actual[(y*16+x)*4+channel].toInt() and 255
                check(abs(expected - found) <= 1.0) { "Mismatch at $x,$y channel $channel expected $expected received $found" }
            }
            println("JEI_GPU renderer=${glGetString(GL_RENDERER)} version=${glGetString(GL_VERSION)} verified=256")
        } finally {
            glDeleteTextures(source)
            glDeleteTextures(target)
            glDeleteFramebuffers(fbo)
            glDeleteBuffers(buffer)
            glDeleteVertexArrays(vao)
            glDeleteProgram(program)
        }
    }
}
