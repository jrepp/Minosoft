/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.terrain.storage

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.camera.CameraUtil
import de.bixilon.minosoft.gui.rendering.graph.WorldViewDistance
import de.bixilon.minosoft.gui.rendering.terrain.distant.distantViewProjection
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.minosoft.gui.rendering.shader.Shader
import de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderPipelineRegistry
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShaderSource
import de.bixilon.minosoft.gui.rendering.system.base.layer.TranslucentLayer
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.opengl.vendor.OpenGlVendor
import de.bixilon.minosoft.gui.rendering.terrain.distant.DistantTerrainMeshStruct
import de.bixilon.minosoft.terrain.model.identity.TerrainBuildIdentity
import de.bixilon.minosoft.terrain.model.identity.TerrainDomain
import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import de.bixilon.minosoft.terrain.model.material.TerrainSemanticMaterialId
import de.bixilon.minosoft.terrain.model.mesh.TerrainArtifactStream
import de.bixilon.minosoft.terrain.model.mesh.TerrainMeshArtifact
import de.bixilon.minosoft.terrain.runtime.*
import de.bixilon.minosoft.terrain.runtime.storage.*
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL41.*
import org.lwjgl.system.MemoryUtil.NULL
import sun.misc.Unsafe
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.test.*

/** Actual region upload/multi-draw and native distant GLSL, with independent pixel/depth oracles. */
class OpenGlFarTerrainBasicTest {
    @Test
    fun `production distant shader and region batches preserve color depth fog light and reveal`() {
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
            window = glfwCreateWindow(SIZE, SIZE, "Far terrain basic acceptance", NULL, NULL)
            check(window != NULL)
            glfwMakeContextCurrent(window)
            GL.createCapabilities()
            exerciseRegion()
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            glfwTerminate()
        }
    }

    private fun exerciseRegion() {
        val context = allocate<RenderContext>()
        val system = OpenGlRenderSystem(context, log = false)
        context::system.forceSet(system)
        context::shaderPipeline.forceSet(ShaderPipelineRegistry())
        system::vendor.forceSet(OpenGlVendor.of(requireNotNull(glGetString(GL_VENDOR)).lowercase()))
        val native = system.shader.createGraphics(source("terrain.vsh"), null, null, null, source("terrain.fsh"))
        native.load()
        val shader = object : Shader(native) {}
        val light = glGenBuffers()
        val color = glGenTextures()
        val depth = glGenTextures()
        val fbo = glGenFramebuffers()
        val staging = OpenGlTerrainStagingBuffer(4096)
        val id = TerrainDeviceRuntimeId(TerrainProcessScopeId(1), 1)
        val device = OpenGlTerrainRegionDevice(system, DistantTerrainMeshStruct, id, 1, 4096, 4096, staging)
        val region = TerrainRegionKey(TerrainDomain.DISTANT, 0, 0, 0, 0, 1)
        val storage = TerrainRegionStorage(region, TerrainRegionExtent(8, 1, 8), device,
            object : TerrainSubmissionCompletion {
                override val deviceRuntime = id
                override fun state(serial: TerrainSubmissionSerial) = TerrainSubmissionState.COMPLETE
            })
        try {
            attach(color, GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE)
            attach(depth, GL_DEPTH_COMPONENT24, GL_DEPTH_COMPONENT, GL_FLOAT)
            glBindFramebuffer(GL_FRAMEBUFFER, fbo)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0)
            assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER))
            glViewport(0, 0, SIZE, SIZE)
            glEnable(GL_DEPTH_TEST)
            glDepthFunc(GL_LESS)
            glDepthMask(true)
            glDisable(GL_CULL_FACE)
            glDisable(GL_BLEND)
            system.shader.shader = shader
            native["uViewProjectionMatrix"] = CameraUtil.perspective((Math.PI / 2).toFloat(), 1f, NEAR, FAR)
            native["uDistantNearFadeStart"] = 0f
            glBindBuffer(GL_UNIFORM_BUFFER, light)
            glUniformBlockBinding(glGetInteger(GL_CURRENT_PROGRAM), glGetUniformBlockIndex(glGetInteger(GL_CURRENT_PROGRAM), "uLightMapBuffer"), 0)
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, light)
            setLight(1f)
            val pages = listOf(page(0), page(1))
            artifact(pages[0], 0xff0000ff.toInt(), -0.8f, -0.1f, 16f).use { assertNotNull(storage.publish(it)) }
            artifact(pages[1], 0x00ff00ff, 0.1f, 0.8f, 64f).use { assertNotNull(storage.publish(it)) }
            val cache = TerrainBatchCache()
            fun submit(selected: List<TerrainPageKey>) {
                assertNotNull(cache.batch(storage, MATERIAL, TerrainViewKey("main"), selected, 1, 1)).use {
                    assertEquals(selected.size, it.commands.size)
                    assertEquals(1, device.draw(it))
                }
            }
            fun draw(selected: List<TerrainPageKey>) {
                clear()
                submit(selected)
            }
            val workBefore = system.work.snapshot()
            draw(pages)
            val workAfter = system.work.snapshot()
            assertEquals(1L, workAfter.physicalDrawCalls - workBefore.physicalDrawCalls)
            assertEquals(2L, workAfter.logicalDrawCommands - workBefore.logicalDrawCommands)
            assertEquals(1L, workAfter.multiDrawElementsBaseVertex - workBefore.multiDrawElementsBaseVertex)
            val batchPixels = pixels()
            assertPixel(16, 32, 255, 0, 0)
            assertPixel(48, 32, 0, 255, 0)
            assertDepth(16, 32, 16.0)
            assertDepth(48, 32, 64.0)
            assertDepthValue(32, 0, 1f)
            // Second page has nonzero vertex and index ranges. The independent draw loop
            // uses separate VAO/VBO/EBO storage and explicit base-vertex commands.
            clear()
            conventionalDraw(system)
            assertContentEquals(batchPixels, pixels())
            draw(pages.take(1))
            assertFalse(batchPixels.contentEquals(pixels()), "Missing-page negative control did not change pixels")
            assertPixel(48, 32, 0, 0, 0)
            assertDepthValue(48, 32, 1f)
            native["minosoftTerrainLoading"] = 0.5f
            draw(pages)
            val revealed = pixels()
            val visible = (0 until SIZE * SIZE).count { revealed[it * 4] != 0.toByte() || revealed[it * 4 + 1] != 0.toByte() }
            val full = (0 until SIZE * SIZE).count { batchPixels[it * 4] != 0.toByte() || batchPixels[it * 4 + 1] != 0.toByte() }
            assertTrue(visible in full * 45 / 100..full * 55 / 100, "Reveal occupancy $visible / $full")
            val revealDepth = BufferUtils.createFloatBuffer(SIZE * SIZE)
            glReadPixels(0, 0, SIZE, SIZE, GL_DEPTH_COMPONENT, GL_FLOAT, revealDepth)
            repeat(SIZE * SIZE) { pixel ->
                if (revealed[pixel * 4] == 0.toByte() && revealed[pixel * 4 + 1] == 0.toByte()) {
                    assertEquals(1f, revealDepth[pixel], "Discarded reveal pixel wrote depth")
                }
            }
            native["minosoftTerrainLoading"] = 0f
            setLight(0.25f)
            draw(pages)
            assertPixel(16, 32, 64, 0, 0)
            setLight(1f)
            native["uDistantFogEnabled"] = true
            native["uDistantFarFogStart"] = 1f
            native["uDistantFarFogEnd"] = 2f
            glUniform4f(glGetUniformLocation(glGetInteger(GL_CURRENT_PROGRAM), "uDistantFogColor"), 0f, 0f, 1f, 1f)
            draw(pages)
            assertPixel(16, 32, 0, 0, 255)
            assertPixel(48, 32, 0, 0, 255)
            assertDepth(48, 32, 64.0)
            // Shared native fog must match the actual near/object fog include, including
            // interpolation of fragment positions across coarse quads.
            native["uDistantSharedFog"] = true
            native["uDistantFarFogStart"] = 10f
            native["uDistantFarFogEnd"] = 100f
            draw(pages)
            val sharedFogPixels = pixels()
            val nearFog = system.shader.createGraphics(source("terrain.vsh"), null, null, null,
                NativeShaderSource(ResourceLocation("minosoft", "tests/far/near-fog.fsh"),
                    "#version 330 core\nin vec4 finColor;\nout vec4 foutColor;\n" + expand("includes/fog.glsl") +
                        "\nvoid main() { foutColor = finColor; fog_set(); }\n"))
            nearFog.load()
            try {
                system.shader.shader = object : Shader(nearFog) {}
                nearFog["uViewProjectionMatrix"] = CameraUtil.perspective((Math.PI / 2).toFloat(), 1f, NEAR, FAR)
                nearFog["uFogStart"] = 100f
                nearFog["uFogDistance"] = 9900f
                nearFog["uFogColor"] = Vec4f(0f, 0f, 1f, 1f)
                nearFog.setUInt("uFogFlags", 3)
                draw(pages)
                val nearFogPixels = pixels()
                assertTrue(sharedFogPixels.indices.all {
                    abs(sharedFogPixels[it].toUByte().toInt() - nearFogPixels[it].toUByte().toInt()) <= 1
                }, "Native near/distant fog diverged beyond one RGBA8 quantization step")
            } finally {
                system.shader.shader = shader
                nearFog.unload()
            }
            native["uDistantSharedFog"] = false
            native["uDistantFogEnabled"] = false

            // A mixed near/DH depth attachment can place the farther green surface over
            // the nearer red one. The production native path must share the host encoding.
            val front = page(3)
            val behind = page(4)
            artifact(front, 0xff0000ff.toInt(), -0.8f, 0.8f, 128f).use { assertNotNull(storage.publish(it)) }
            artifact(behind, 0x00ff00ff, -0.8f, 0.8f, 160f).use { assertNotNull(storage.publish(it)) }
            val oldHost = CameraUtil.perspective((Math.PI / 2).toFloat(), 1f, 0.01f, 400f)
            val sharedHost = CameraUtil.perspective((Math.PI / 2).toFloat(), 1f, 0.01f,
                WorldViewDistance.sharedNativeFarPlane(400f, 2048))
            clear()
            native["uViewProjectionMatrix"] = distantViewProjection(oldHost, Mat4f(), 0.01f, 23, separateDepth = true)
            submit(listOf(behind))
            native["uViewProjectionMatrix"] = oldHost
            submit(listOf(front))
            assertPixel(32, 32, 0, 255, 0) // required wrong-domain negative control
            clear()
            native["uViewProjectionMatrix"] = distantViewProjection(sharedHost, Mat4f(), 0.01f, 23, separateDepth = false)
            submit(listOf(behind))
            native["uViewProjectionMatrix"] = sharedHost
            submit(listOf(front))
            assertPixel(32, 32, 255, 0, 0)
            native["uViewProjectionMatrix"] = CameraUtil.perspective((Math.PI / 2).toFloat(), 1f, NEAR, FAR)
            draw(pages)
            val water = page(2)
            artifact(water, 0x0000ff80, -0.8f, 0.8f, 32f, WATER).use { assertNotNull(storage.publish(it)) }
            native["uDistantWater"] = true
            system.set(TranslucentLayer.settings)
            assertNotNull(cache.batch(storage, WATER, TerrainViewKey("main"), listOf(water), 1, 1)).use {
                assertEquals(1, device.draw(it))
            }
            assertDepth(16, 32, 16.0)
            assertDepth(48, 32, 32.0) // actual translucent layer retains depth writes
            assertPixel(16, 32, 255, 0, 0) // opaque foreground rejects water behind it
            assertPixel(48, 32, 0, 127, 128) // water blends over the more distant solid
            assertEquals(GL_NO_ERROR, glGetError())
            println("FAR_TERRAIN_BASIC_GPU: production region pages, independent loop equality, metric depth, clear depth, missing-page control, 50% reveal, lightmap, shared fog/depth and water/foreground depth passed on ${glGetString(GL_RENDERER)} / ${glGetString(GL_VERSION)}")
        } finally {
            glFinish()
            device.close()
            staging.close()
            native.unload()
            glDeleteBuffers(light)
            glDeleteFramebuffers(fbo)
            glDeleteTextures(color)
            glDeleteTextures(depth)
            context.shaderPipeline.close()
        }
        assertEquals(0, system.resources.snapshot().live, "Region fixture leaked tracked OpenGL resources")
    }

    private fun setLight(value: Float) {
        val data = BufferUtils.createFloatBuffer(256 * 4)
        repeat(256) { data.put(value).put(value).put(value).put(1f) }
        data.flip()
        glBufferData(GL_UNIFORM_BUFFER, data, GL_STATIC_DRAW)
    }

    private fun attach(id: Int, internal: Int, format: Int, type: Int) {
        glBindTexture(GL_TEXTURE_2D, id)
        glTexImage2D(GL_TEXTURE_2D, 0, internal, SIZE, SIZE, 0, format, type, 0L)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
    }

    private fun conventionalDraw(system: OpenGlRenderSystem) {
        val vao = glGenVertexArrays()
        val vertices = glGenBuffers()
        val indices = glGenBuffers()
        try {
            system.bindVertexArray(vao)
            system.bindBuffer(GL_ARRAY_BUFFER, vertices)
            val data = BufferUtils.createByteBuffer(8 * STRIDE)
            data.put(vertices(0xff0000ff.toInt(), -0.8f, -0.1f, 16f))
            data.put(vertices(0x00ff00ff, 0.1f, 0.8f, 64f)).flip()
            glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW)
            for ((index, count, offset) in listOf(Triple(0, 3, 0L), Triple(1, 1, 12L), Triple(2, 1, 16L), Triple(3, 1, 20L))) {
                glVertexAttribPointer(index, count, GL_FLOAT, false, STRIDE, offset)
                glEnableVertexAttribArray(index)
            }
            system.bindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices)
            val elements = BufferUtils.createIntBuffer(12).put(intArrayOf(0, 1, 2, 0, 2, 3, 0, 1, 2, 0, 2, 3)).flip()
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, elements, GL_STATIC_DRAW)
            glDrawElementsBaseVertex(GL_TRIANGLES, 6, GL_UNSIGNED_INT, 0L, 0)
            glDrawElementsBaseVertex(GL_TRIANGLES, 6, GL_UNSIGNED_INT, 24L, 4)
        } finally {
            system.bindVertexArray(0)
            glDeleteBuffers(vertices)
            glDeleteBuffers(indices)
            system.invalidateBuffer(vertices)
            system.invalidateBuffer(indices)
            glDeleteVertexArrays(vao)
        }
    }

    private fun artifact(page: TerrainPageKey, color: Int, left: Float, right: Float, distance: Float,
                         material: TerrainSemanticMaterialId = MATERIAL): TerrainMeshArtifact {
        val identity = TerrainBuildIdentity(page, 1, 1, 1, 1, 1, 0, 1)
        val indices = ByteBuffer.allocate(24).order(ByteOrder.nativeOrder())
        intArrayOf(0, 1, 2, 0, 2, 3).forEach(indices::putInt)
        return TerrainMeshArtifact(identity, listOf(TerrainArtifactStream("solid", material, STRIDE,
            vertices(color, left, right, distance), 4, indices.array())), null, 0)
    }

    private fun vertices(color: Int, left: Float, right: Float, distance: Float): ByteArray {
        val data = ByteBuffer.allocate(4 * STRIDE).order(ByteOrder.nativeOrder())
        for ((x, y) in listOf(left to -0.6f, right to -0.6f, right to 0.6f, left to 0.6f)) {
            data.putFloat(x * distance).putFloat(y * distance).putFloat(-distance)
            data.putInt(color).putInt(0xff).putInt(1 or (2 shl 11))
        }
        return data.array()
    }

    private fun clear() {
        glClearColor(0f, 0f, 0f, 1f)
        glClearDepth(1.0)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
    }
    private fun pixels(): ByteArray {
        val data = BufferUtils.createByteBuffer(SIZE * SIZE * 4)
        glReadPixels(0, 0, SIZE, SIZE, GL_RGBA, GL_UNSIGNED_BYTE, data)
        return ByteArray(data.capacity()).also(data::get)
    }
    private fun assertPixel(x: Int, y: Int, r: Int, g: Int, b: Int) {
        val data = BufferUtils.createByteBuffer(4)
        glReadPixels(x, y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, data)
        listOf(r, g, b).forEachIndexed { i, expected ->
            assertTrue(abs(data[i].toUByte().toInt() - expected) <= 1,
                "Pixel ($x,$y) channel $i: expected $expected, got ${data[i].toUByte().toInt()}")
        }
    }
    private fun assertDepth(x: Int, y: Int, distance: Double) {
        val expected = (FAR.toDouble() / (FAR - NEAR)) * (1.0 - NEAR / distance)
        assertDepthValue(x, y, expected.toFloat())
        val raw = BufferUtils.createFloatBuffer(1)
        glReadPixels(x, y, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, raw)
        val reconstructed = FAR * NEAR / (FAR - raw[0].toDouble() * (FAR - NEAR))
        assertTrue(abs(reconstructed - distance) < 0.01, "$distance reconstructed as $reconstructed")
    }
    private fun assertDepthValue(x: Int, y: Int, expected: Float) {
        val raw = BufferUtils.createFloatBuffer(1)
        glReadPixels(x, y, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, raw)
        assertTrue(abs(raw[0] - expected) <= 2f / 16_777_215f, "Depth ${raw[0]} expected $expected")
    }
    private fun source(name: String): NativeShaderSource = NativeShaderSource(ResourceLocation("minosoft", "tests/far/$name"), expand("distant/terrain/$name"))
    private fun expand(path: String): String {
        val base = "assets/minosoft/rendering/shader/"
        val text = requireNotNull(javaClass.classLoader.getResourceAsStream(base + path)).bufferedReader().use { it.readText() }
        return Regex("#include \\\"minosoft:([^\\\"]+)\\\"").replace(text) { expand("includes/${it.groupValues[1]}.glsl") }
    }
    private fun page(x: Long) = TerrainPageKey(TerrainDomain.DISTANT, 0, x, 0, 0, 1)
    private inline fun <reified T> allocate(): T = unsafe.allocateInstance(T::class.java) as T
    private companion object {
        const val SIZE = 64
        const val STRIDE = 24
        const val NEAR = 0.1f
        const val FAR = 100f
        val MATERIAL = TerrainSemanticMaterialId("minosoft:terrain/distant-opaque")
        val WATER = TerrainSemanticMaterialId("minosoft:terrain/distant-water")
        val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null) as Unsafe
    }
}
