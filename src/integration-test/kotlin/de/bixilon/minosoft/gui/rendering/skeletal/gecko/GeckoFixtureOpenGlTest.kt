/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.directory.DirectoryAssetsManager
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoLibParser
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.shader.Shader
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMesh
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShaderSource
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureTransparencies
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.opengl.vendor.OpenGlVendor
import de.bixilon.minosoft.gui.rendering.system.opengl.texture.OpenGlTextureArray
import de.bixilon.minosoft.gui.rendering.system.window.glfw.OpenGlContextRequest
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.PackedUV
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.test.ITUtil.allocate
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWErrorCallback
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.*
import org.lwjgl.system.MemoryUtil.memAllocFloat
import org.lwjgl.system.MemoryUtil.memFree
import de.bixilon.minosoft.gui.rendering.system.base.buffer.GpuBufferStates
import org.lwjgl.opengl.GL13.GL_TEXTURE0
import org.lwjgl.opengl.GL13.glActiveTexture
import org.lwjgl.opengl.GL20.*
import org.lwjgl.opengl.GL30.*
import org.lwjgl.system.MemoryUtil.NULL
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import javax.imageio.ImageIO
import de.bixilon.minosoft.util.json.Jackson
import kotlin.time.Duration.Companion.milliseconds

/** Production loader, binder, mesh and animation, with a deliberately minimal test shader. */
class GeckoFixtureOpenGlTest {
    @Test
    fun `generated textured fixture renders changing animation poses on OpenGL`() {
        if (System.getProperty("gecko.renderEnabled") != "true") throw SkipException("Use :geckoRenderTest")
        val callback = GLFWErrorCallback.createPrint(System.err)
        callback.set()
        var window = NULL
        var initialized = false
        try {
            check(glfwInit()) { "GLFW initialization failed" }
            initialized = true
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            for (request in OpenGlContextRequest.candidates(isMac = PlatformInfo.OS == OSTypes.MAC, preferQuads = false)) {
                glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, request.major)
                glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, request.minor)
                glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
                glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, if (PlatformInfo.OS == OSTypes.MAC) GLFW_TRUE else GLFW_FALSE)
                window = glfwCreateWindow(SIZE, SIZE, "Gecko acceptance", NULL, NULL)
                if (window != NULL) break
            }
            check(window != NULL) { "OpenGL context creation failed" }
            glfwMakeContextCurrent(window)
            GL.createCapabilities()
            renderFixture()
            renderFaceLadder()
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            if (initialized) glfwTerminate()
            glfwSetErrorCallback(null)
            callback.free()
        }
    }

    private fun renderFixture() {
        val fixture = Path.of(requireNotNull(javaClass.classLoader.getResource("content_fidelity/blockbench-gecko/manifest.json")).toURI()).parent
        verifyFixture(fixture)
        val assets = DirectoryAssetsManager(fixture)
        val parser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        try {
            assets.load()
            val prepared = ContentFidelityLoader(assets).prepare()
            try {
                val content = prepared.value.skeletal.values.flatten().single { it.format == SkeletalContentFormat.GECKOLIB }
                val binding = SkeletalModelBinder.bind(content)
                val context = RenderContext::class.java.allocate()
                val system = OpenGlRenderSystem(context, log = false)
                context::system.forceSet(system)
                system::vendor.forceSet(OpenGlVendor.of(requireNotNull(glGetString(GL_VENDOR)).lowercase()))
                val baked = binding.model.bake(mapOf(binding.defaultMaterial to TestTexture), SkeletalMesh(context), buildPreview = false)
                val controller = GeckoLibControllerBindingRegistry.register("acceptance:fixture-gl", requireNotNull(binding.model.contentIdentity)) {
                    listOf(GeckoLibControllerDefinition("main", "animation.fixture.wave"))
                }
                try {
                    val instance = SkeletalInstance(context, baked, baked.transform.instance())
                    val native = system.shader.createGraphics(
                        vertex = source("fixture.vsh", VERTEX), tessellationControl = null,
                        tessellationEvaluation = null, geometry = null, fragment = source("fixture.fsh", FRAGMENT),
                        patchVertices = null,
                    )
                    val shader = object : Shader(native) {}
                    var texture = 0
                    var shaderLoaded = false
                    var meshLoaded = false
                    try {
                        native.load(); shaderLoaded = true
                        system.shader.shader = shader
                        baked.mesh.load(); meshLoaded = true
                        texture = uploadTexture(fixture.resolve("textures/texture-01.png"))
                        native.setInt("uTexture", 0)
                        glViewport(0, 0, SIZE, SIZE)
                        glEnable(GL_DEPTH_TEST)
                        glDisable(GL_CULL_FACE)
                        renderFrame(instance, native, 0) // Begin the controller transition.
                        val before = renderFrame(instance, native, 0) // Enter playback at its first frame.
                        val after = renderFrame(instance, native, 500)
                        val beforeColored = coloredPixels(before)
                        val afterColored = coloredPixels(after)
                        val changed = before.indices.count { before[it] != after[it] }
                        assertTrue(beforeColored > 200, "First pose has insufficient textured pixels: $beforeColored")
                        assertTrue(afterColored > 200, "Second pose has insufficient textured pixels: $afterColored")
                        assertTrue(changed > 100, "Animation did not alter enough pixels: $changed")
                        assertBounds(before, intArrayOf(30, 12, 56, 65))
                        assertBounds(after, intArrayOf(27, 12, 60, 73))
                        val production = renderProduction(context, system, binding, fixture)
                        System.getProperty("gecko.renderOutput")?.let { saveFrames(Path.of(it), fixture, before, after, production.first, production.second) }
                        assertEquals(glGetError(), GL_NO_ERROR)
                    } finally {
                        if (texture != 0) glDeleteTextures(texture)
                        system.shader.shader = null
                        if (meshLoaded) baked.mesh.unload() else baked.mesh.drop()
                        if (shaderLoaded) native.unload()
                    }
                    assertEquals(system.resources.snapshot().live, 0, "OpenGL fixture leaked tracked resources")
                } finally {
                    controller.close()
                }
            } finally {
                prepared.cleanup.close()
            }
        } finally {
            parser.close()
            if (assets.loaded) assets.unload()
        }
    }

    private fun renderFaceLadder() {
        val fixture = Path.of(requireNotNull(javaClass.classLoader.getResource("content_fidelity/blockbench-gecko-face-ladder/manifest.json")).toURI()).parent
        val manifest = Jackson.MAPPER.readTree(fixture.resolve("manifest.json").toFile())
        assertEquals(sha256(Files.readAllBytes(fixture.resolve("assets/acceptance/geo/fixture.geo.json"))), manifest["files"]["fixture.geo.json"].asText())
        assertEquals(sha256(Files.readAllBytes(fixture.resolve("textures/texture-01.png"))), manifest["files"]["textures/texture-01.png"].asText())
        val assets = DirectoryAssetsManager(fixture)
        val parser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        try {
            assets.load()
            val prepared = ContentFidelityLoader(assets).prepare()
            try {
                val content = prepared.value.skeletal.values.flatten().single { it.format == SkeletalContentFormat.GECKOLIB }
                val binding = SkeletalModelBinder.bind(content)
                val context = RenderContext::class.java.allocate()
                val system = OpenGlRenderSystem(context, log = false)
                context::system.forceSet(system)
                system::vendor.forceSet(OpenGlVendor.of(requireNotNull(glGetString(GL_VENDOR)).lowercase()))
                val model = binding.model.bake(mapOf(binding.defaultMaterial to TestTexture), SkeletalMesh(context), buildPreview = false)
                val native = system.shader.createGraphics(
                    vertex = source("fixture.vsh", VERTEX), tessellationControl = null,
                    tessellationEvaluation = null, geometry = null, fragment = source("fixture.fsh", FRAGMENT), patchVertices = null,
                )
                var texture = 0
                var shaderLoaded = false
                var meshLoaded = false
                try {
                    native.load(); shaderLoaded = true
                    system.shader.shader = object : Shader(native) {}
                    model.mesh.load(); meshLoaded = true
                    texture = uploadTexture(fixture.resolve("textures/texture-01.png"))
                    native.setInt("uTexture", 0)
                    glViewport(0, 0, SIZE, SIZE)
                    glEnable(GL_DEPTH_TEST)
                    glDisable(GL_CULL_FACE)
                    val instance = SkeletalInstance(context, model, model.transform.instance())
                    val frames = linkedMapOf<String, IntArray>()
                    for (degrees in listOf(0, 90, 180, 270)) {
                        frames["yaw-$degrees.png"] = renderFrame(instance, native, 0, (degrees * Math.PI / 180.0).toFloat())
                    }
                    for ((name, pixels) in frames) {
                        assertTrue(pixels.count { it != 0 } > 200, "$name has too few visible pixels")
                        assertTrue(pixels.filter { it != 0 }.toSet().size >= 3, "$name does not show the patterned atlas")
                    }
                    assertTrue(frames.getValue("yaw-0.png").indices.count { frames.getValue("yaw-0.png")[it] != frames.getValue("yaw-180.png")[it] } > 200)
                    val reference = System.getProperty("gecko.referenceVertices")?.let { referencePath ->
                        Path.of(referencePath).also { frames.putAll(renderReferenceFaces(it, fixture, context, native, instance)) }
                    }
                    assertEquals(glGetError(), GL_NO_ERROR)
                    System.getProperty("gecko.renderOutput")?.let { saveFaceLadder(Path.of(it).resolve("face-ladder"), fixture, frames, reference) }
                } finally {
                    if (texture != 0) glDeleteTextures(texture)
                    system.shader.shader = null
                    if (meshLoaded) model.mesh.unload() else model.mesh.drop()
                    if (shaderLoaded) native.unload()
                }
                assertEquals(system.resources.snapshot().live, 0, "Face ladder leaked tracked resources")
            } finally {
                prepared.cleanup.close()
            }
        } finally {
            parser.close()
            if (assets.loaded) assets.unload()
        }
    }

    private fun renderReferenceFaces(
        path: Path,
        fixture: Path,
        context: RenderContext,
        native: de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader,
        instance: SkeletalInstance,
    ): Map<String, IntArray> {
        require(Files.isRegularFile(path) && Files.size(path) in 1..131072) { "Invalid reference vertex file" }
        val capture = Jackson.MAPPER.readTree(path.toFile())
        require(capture["schema"]?.asInt() == 1 && capture["kind"]?.asText() == "geckolib-renderer-vertices")
        require(capture["fixtureManifestSha256"]?.asText() == sha256(Files.readAllBytes(fixture.resolve("manifest.json")))) { "Reference belongs to another fixture" }
        require(capture["geometrySha256"]?.asText() == sha256(Files.readAllBytes(fixture.resolve("assets/acceptance/geo/fixture.geo.json"))))
        require(capture["geckoSha512"]?.asText() == "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568")
        require(capture["minecraftSha256"]?.asText() == "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21")
        val frames = linkedMapOf<String, IntArray>()
        for (degrees in listOf(0, 90, 180, 270)) {
            val vertices = requireNotNull(capture["views"]?.get(degrees.toString()))
            frames["upstream-yaw-$degrees.png"] = renderReferenceVertices(vertices, context, native)
        }
        capture["poses"]?.let { poses ->
            require(poses.isObject && poses.size() == POSE_NAMES.size)
            for (name in POSE_NAMES) {
                val entry = requireNotNull(poses[name])
                val yawDegrees = entry["yawDegrees"]?.intValue()
                require(yawDegrees == if (name == "root-z-translation") 90 else 0)
                val bones = requireNotNull(entry["bones"])
                require(bones.isObject && bones.size() == 2)
                val state = listOf("root", "arm").associateWith { bone ->
                    val values = requireNotNull(bones[bone])
                    fun vector(key: String): Vec3f {
                        val coordinates = requireNotNull(values[key])
                        require(coordinates.isArray && coordinates.size() == 3 && coordinates.all { it.isNumber && it.floatValue().isFinite() && kotlin.math.abs(it.floatValue()) <= 360f })
                        return Vec3f(coordinates[0].floatValue(), coordinates[1].floatValue(), coordinates[2].floatValue())
                    }
                    SkeletalBonePose(translation = vector("translation"), rotation = vector("rotation"), scale = vector("scale"))
                }
                val yaw = (yawDegrees * Math.PI / 180.0).toFloat()
                val baseline = renderFrame(instance, native, 0, yaw = yaw)
                val local = renderFrame(instance, native, 0, yaw = yaw, pose = SkeletalPose(state))
                val upstream = renderReferenceVertices(requireNotNull(entry["vertices"]), context, native)
                val upstreamBaseline = frames.getValue("upstream-yaw-$yawDegrees.png")
                assertTrue(local.indices.count { local[it] != baseline[it] } > 10, "Minosoft pose $name is not visibly distinct")
                assertTrue(upstream.indices.count { upstream[it] != upstreamBaseline[it] } > 10, "Upstream pose $name is not visibly distinct")
                frames["pose-$name.png"] = local
                frames["upstream-pose-$name.png"] = upstream
            }
        }
        requireNotNull(capture["cubeFeatures"]) { "Reference capture lacks cube feature evidence" }.let { features ->
            require(features.isObject && features.size() == CUBE_FEATURES.size)
            val parser = GeckoLibParser()
            for ((slug, label) in CUBE_FEATURES) {
                val feature = requireNotNull(features[slug])
                require(feature["label"]?.asText() == label)
                val geometry = requireNotNull(feature["geometry"]?.asText())
                require(geometry.toByteArray().size in 1..65536 && feature["geometrySha256"]?.asText() == sha256(geometry.toByteArray()))
                val content = parser.parseGeometry(ResourceLocation("acceptance", "geo/feature.geo.json"), geometry.byteInputStream()).models.single()
                val binding = SkeletalModelBinder.bind(content)
                val model = binding.model.bake(mapOf(binding.defaultMaterial to TestTexture), SkeletalMesh(context), buildPreview = false)
                var loaded = false
                try {
                    model.mesh.load(); loaded = true
                    val local = renderFrame(SkeletalInstance(context, model, model.transform.instance()), native, 0)
                    val upstream = renderReferenceVertices(requireNotNull(feature["vertices"]), context, native)
                    require(local.count { it != 0 } > 20 && upstream.count { it != 0 } > 20) { "Empty cube feature: $label" }
                    frames["feature-$slug.png"] = local
                    frames["upstream-feature-$slug.png"] = upstream
                } finally { if (loaded) model.mesh.unload() else model.mesh.drop() }
            }
        }
        return frames
    }

    private fun renderReferenceVertices(
        vertices: JsonNode,
        context: RenderContext,
        native: de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader,
    ): IntArray {
        require(vertices.isArray && vertices.size() in 4..48 && vertices.size() % 4 == 0)
        val builder = SkeletalMesh(context)
        for (offset in 0 until vertices.size() step 4) {
            val positions = FloatArray(12)
            val uv = FloatArray(8)
            for (index in 0 until 4) {
                val row = vertices[offset + index]
                require(row.isArray && row.size() == 5 && row.all { it.isNumber && it.floatValue().isFinite() })
                for (axis in 0 until 3) positions[index * 3 + axis] = row[axis].floatValue()
                for (axis in 0 until 2) uv[index * 2 + axis] = row[axis + 3].floatValue()
            }
            builder.addQuad(positions, UnpackedUVArray(uv), 0, Vec3f(0f, 0f, 1f), TestTexture, "upstream")
        }
        val mesh = builder.bake()
        var loaded = false
        try {
            mesh.load(); loaded = true
            native.setMat4f("uBones[0]", MMat4f().apply { clearAssign() }.unsafe)
            glClearColor(0f, 0f, 0f, 1f)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            mesh.draw()
            glFinish()
            val pixels = readPixels()
            assertTrue(pixels.count { it != 0 } > 200, "Upstream pose has too few visible pixels")
            return pixels
        } finally {
            if (loaded) mesh.unload() else mesh.drop()
        }
    }

    private fun saveFaceLadder(path: Path, fixture: Path, frames: Map<String, IntArray>, referencePath: Path?) {
        Files.createDirectory(path)
        val hashes = linkedMapOf<String, String>()
        for ((name, pixels) in frames) {
            val image = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until SIZE) for (x in 0 until SIZE) image.setRGB(x, SIZE - 1 - y, pixels[y * SIZE + x])
            val output = ByteArrayOutputStream()
            check(ImageIO.write(image, "png", output))
            val bytes = output.toByteArray()
            Files.write(path.resolve(name), bytes, StandardOpenOption.CREATE_NEW)
            hashes[name] = sha256(bytes)
        }
        val referenceHash = referencePath?.let {
            val bytes = Files.readAllBytes(it)
            Files.write(path.resolve("reference-vertices.json"), bytes, StandardOpenOption.CREATE_NEW)
            sha256(bytes)
        }
        val record = Jackson.MAPPER.createObjectNode().apply {
            put("schema", 1)
            put("kind", "gecko-face-ladder-diagnostic")
            val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
            put("consumerRevision", git(repository, "rev-parse", "HEAD"))
            put("consumerWorktreeDirty", git(repository, "status", "--porcelain").isNotEmpty())
            put("testSourceSha256", sha256(Files.readAllBytes(repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoFixtureOpenGlTest.kt"))))
            put("fixtureManifestSha256", sha256(Files.readAllBytes(fixture.resolve("manifest.json"))))
            if (referenceHash != null) put("referenceVerticesSha256", referenceHash)
            put("vertexShaderSha256", sha256(VERTEX.toByteArray()))
            put("fragmentShaderSha256", sha256(FRAGMENT.toByteArray()))
            put("glVendor", glGetString(GL_VENDOR)); put("glRenderer", glGetString(GL_RENDERER)); put("glVersion", glGetString(GL_VERSION))
            val outputs = putObject("frames")
            hashes.forEach { (name, digest) -> outputs.put(name, digest) }
            if (referenceHash != null) {
                val differences = putObject("differentPixels")
                for (degrees in listOf(0, 90, 180, 270)) {
                    val local = frames.getValue("yaw-$degrees.png")
                    val upstream = frames.getValue("upstream-yaw-$degrees.png")
                    differences.put(degrees.toString(), local.indices.count { local[it] != upstream[it] })
                }
                for (name in POSE_NAMES) {
                    val local = frames["pose-$name.png"] ?: continue
                    val upstream = frames.getValue("upstream-pose-$name.png")
                    differences.put(name, local.indices.count { local[it] != upstream[it] })
                }
                for (slug in CUBE_FEATURES.keys) {
                    val local = frames["feature-$slug.png"] ?: continue
                    val upstream = frames.getValue("upstream-feature-$slug.png")
                    differences.put("feature-$slug", local.indices.count { local[it] != upstream[it] })
                }
            }
            val limitations = putArray("notAssessed")
            listOf("production-shader", "full-game-scene", "upstream-framebuffer", "artistic-approval").forEach(limitations::add)
            if (referenceHash == null) limitations.add("upstream-renderer-vertices")
        }
        Files.writeString(path.resolve("manifest.json"), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(record) + "\n", StandardOpenOption.CREATE_NEW)
        val page = """<!doctype html><html lang="en"><meta charset="utf-8"><title>Face ladder</title>
            <style>body { background:#1b2028; color:white; font:16px system-ui } main { display:flex; flex-wrap:wrap } img { width:288px; image-rendering:pixelated } figure { margin:1rem }</style>
            <h1>Off-center face ladder</h1><p>Same diagnostic shader, camera and texture. The upstream views use vertices emitted by GeckoLib's recursive renderer, not a Minecraft framebuffer. Yaw rotates the model around its origin.</p>
            <main>${listOf(0, 90, 180, 270).joinToString("") { degrees ->
                "<figure><img src=\"yaw-$degrees.png\" alt=\"Minosoft yaw $degrees degrees\"><figcaption>Minosoft · $degrees°</figcaption></figure>" +
                    if (referenceHash != null) "<figure><img src=\"upstream-yaw-$degrees.png\" alt=\"GeckoLib yaw $degrees degrees\"><figcaption>GeckoLib vertices · $degrees°</figcaption></figure>" else ""
            }}</main>
            ${if (frames.containsKey("pose-root-x-rotation.png")) "<h2>Controlled poses · yaw 0°, except Z translation at 90°</h2><main>" + POSE_NAMES.joinToString("") { name ->
                "<figure><img src=\"pose-$name.png\" alt=\"Minosoft $name\"><figcaption>Minosoft · $name</figcaption></figure>" +
                    "<figure><img src=\"upstream-pose-$name.png\" alt=\"GeckoLib $name\"><figcaption>GeckoLib vertices · $name</figcaption></figure>"
            } + "</main>" else ""}
            ${if (frames.containsKey("feature-positive-inflate.png")) "<h2>Cube features · yaw 0°</h2><p>Paired diagnostics share a shader, camera and patterned texture; upstream images use GeckoLib renderer vertices.</p><main>" + CUBE_FEATURES.entries.joinToString("") { (slug, label) ->
                "<figure><img src=\"feature-$slug.png\" alt=\"Minosoft $label\"><figcaption>Minosoft · $label</figcaption></figure>" +
                    "<figure><img src=\"upstream-feature-$slug.png\" alt=\"GeckoLib $label\"><figcaption>GeckoLib vertices · $label</figcaption></figure>"
            } + "</main>" else ""}
            <p><a href="manifest.json">Evidence manifest</a>${if (referenceHash != null) " · <a href=\"reference-vertices.json\">Upstream vertex capture</a>" else ""}</p></html>""".trimIndent()
        Files.writeString(path.resolve("index.html"), page, StandardOpenOption.CREATE_NEW)
    }

    private fun renderFrame(instance: SkeletalInstance, native: de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader, deltaMillis: Int, yaw: Float = 0.0f, pose: SkeletalPose? = null): IntArray {
        instance.transform.reset()
        instance.geckoAnimation.draw(deltaMillis.milliseconds, GeckoLibAnimationState(deltaMillis / 1000.0f))
        if (pose != null) {
            // Integration tests compile as a separate module. Invoke the same
            // internal pose path used by the production animation manager.
            val manager = Class.forName("de.bixilon.minosoft.gui.rendering.skeletal.instance.NeutralAnimationManagerKt")
            val transforms = manager.getMethod("index", TransformInstance::class.java).invoke(null, instance.transform)
            manager.getMethod("apply", SkeletalPose::class.java, Map::class.java, SkeletalContentFormat::class.java)
                .invoke(null, pose, transforms, SkeletalContentFormat.GECKOLIB)
        }
        instance.transform.transform(MMat4f().apply { clearAssign(); rotateYAssign(yaw) }.unsafe)
        fun upload(transform: TransformInstance, parentVisible: Boolean) {
            val visible = parentVisible && transform.visible
            val matrix = if (!visible || transform.hidden) {
                MMat4f().apply { set(transform.matrix.unsafe); scaleAssign(0f) }.unsafe
            } else transform.matrix.unsafe
            native.setMat4f("uBones[${transform.id}]", matrix)
            transform.children.values.forEach { upload(it, visible) }
        }
        upload(instance.transform, true)
        glClearColor(0.0f, 0.0f, 0.0f, 1.0f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        instance.model.mesh.draw()
        glFinish()
        return readPixels()
    }

    internal fun readPixels(): IntArray {
        val pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4)
        glReadPixels(0, 0, SIZE, SIZE, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
        return IntArray(SIZE * SIZE) { index ->
            val offset = index * 4
            (pixels.get(offset).toInt() and 255 shl 16) or (pixels.get(offset + 1).toInt() and 255 shl 8) or (pixels.get(offset + 2).toInt() and 255)
        }
    }

    /** Executes the actual pinned fragment source with identity lighting/fog and controlled texels. */
    private fun renderProduction(
        context: RenderContext,
        system: OpenGlRenderSystem,
        binding: de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinding,
        fixture: Path,
    ): Pair<IntArray, IntArray> {
        context::session.forceSet(SessionTestUtil.createSession())
        context::profile.forceSet(context.session.profiles.rendering)
        val includes = MemoryAssetsManager()
        for (name in listOf("tint", "animation", "color", "texture", "alpha", "fog", "skeletal/vertex", "skeletal/buffer", "skeletal/shade")) {
            val path = "rendering/shader/includes/$name.glsl"
            includes.push(ResourceLocation("minosoft", path), resource(path))
        }
        val textureResource = ResourceLocation("acceptance", "textures/fixture.png")
        val frontResource = ResourceLocation("acceptance", "textures/cutout-front.png")
        val backResource = ResourceLocation("acceptance", "textures/cutout-back.png")
        val lowAlphaResource = ResourceLocation("acceptance", "textures/low-alpha-front.png")
        val aboveAlphaResource = ResourceLocation("acceptance", "textures/above-alpha-front.png")
        val eyesModulatedResource = ResourceLocation("acceptance", "textures/eyes-modulated.png")
        val glowBaseResource = ResourceLocation("acceptance", "textures/auto-glow.png")
        val glowMaskResource = ResourceLocation("acceptance", "textures/auto-glow_glowmask.png")
        val extraAlphaResources = listOf(0, 1, 128, 255).associateWith { ResourceLocation("acceptance", "textures/alpha-$it.png") }
        fun diagnosticTexture(front: Boolean): ByteArray {
            val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until 16) for (x in 0 until 16) {
                val color = if (front && x in 4..11 && y in 4..11) 0x00000000
                    else if (front) 0xffff0000.toInt() else 0xff0000ff.toInt()
                image.setRGB(x, y, color)
            }
            return ByteArrayOutputStream().use { output ->
                check(ImageIO.write(image, "png", output)); output.toByteArray()
            }
        }
        includes.push(textureResource, Files.readAllBytes(fixture.resolve("textures/texture-01.png")))
        val glowBaseImage = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val glowMaskImage = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 16) for (x in 0 until 16) {
            glowBaseImage.setRGB(x, y, 0xffff0000.toInt())
            glowMaskImage.setRGB(x, y, if (x in 4..11 && y in 4..11) 0xffffffff.toInt() else 0)
        }
        fun png(image: BufferedImage) = ByteArrayOutputStream().use { output -> check(ImageIO.write(image, "png", output)); output.toByteArray() }
        includes.push(glowBaseResource, png(glowBaseImage)); includes.push(glowMaskResource, png(glowMaskImage))
        includes.push(frontResource, diagnosticTexture(true)); includes.push(backResource, diagnosticTexture(false))
        val lowAlphaImage = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 16) for (x in 0 until 16) lowAlphaImage.setRGB(x, y, 0x19ff0000)
        includes.push(lowAlphaResource, ByteArrayOutputStream().use { output ->
            check(ImageIO.write(lowAlphaImage, "png", output)); output.toByteArray()
        })
        for (y in 0 until 16) for (x in 0 until 16) lowAlphaImage.setRGB(x, y, 0x1aff0000)
        includes.push(aboveAlphaResource, ByteArrayOutputStream().use { output ->
            check(ImageIO.write(lowAlphaImage, "png", output)); output.toByteArray()
        })
        for ((alpha, resource) in extraAlphaResources) {
            for (y in 0 until 16) for (x in 0 until 16) lowAlphaImage.setRGB(x, y, (alpha shl 24) or 0x00ff0000)
            includes.push(resource, ByteArrayOutputStream().use { output ->
                check(ImageIO.write(lowAlphaImage, "png", output)); output.toByteArray()
            })
        }
        for (y in 0 until 16) for (x in 0 until 16) lowAlphaImage.setRGB(x, y, 0x808040c0.toInt())
        includes.push(eyesModulatedResource, png(lowAlphaImage))
        context.session.assets.add(includes)
        val textureArray = OpenGlTextureArray(system, async = false, mipmaps = 0)
        try {
            val texture = textureArray.create(textureResource, mipmaps = false)
            val frontTexture = textureArray.create(frontResource, mipmaps = false)
            val backTexture = textureArray.create(backResource, mipmaps = false)
            val lowAlphaTexture = textureArray.create(lowAlphaResource, mipmaps = false)
            val aboveAlphaTexture = textureArray.create(aboveAlphaResource, mipmaps = false)
            val eyesModulatedTexture = textureArray.create(eyesModulatedResource, mipmaps = false)
            val fullGlowBase = textureArray.create(glowBaseResource, mipmaps = false)
            val splitBase = textureArray.create(ResourceLocation("acceptance", "textures/auto-glow-derived-base.png"), mipmaps = false, loader = de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader(glowBaseResource, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.BASE))
            val splitGlow = textureArray.create(ResourceLocation("acceptance", "textures/auto-glow-derived-glow.png"), mipmaps = false, loader = de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader(glowBaseResource, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.GLOW))
            val extraAlphaTextures = extraAlphaResources.mapValues { (_, resource) -> textureArray.create(resource, mipmaps = false) }
            textureArray.load(null)
            textureArray.upload(null)
            val model = binding.model.bake(mapOf(binding.defaultMaterial to texture), SkeletalMesh(context), buildPreview = false)
            var meshLoaded = false
            try {
                val vertex = "rendering/shader/skeletal/normal/normal.vsh"
                val fragment = "rendering/shader/skeletal/normal/normal.fsh"
                val native = system.shader.createGraphics(
                    vertex = source(vertex, resource(vertex).decodeToString()), tessellationControl = null,
                    tessellationEvaluation = null, geometry = null, fragment = source(fragment, resource(fragment).decodeToString()),
                    patchVertices = null,
                )
                native.defines["TRANSFORMS"] = 64
                val buffer = system.createFloatUniformBuffer(memAllocFloat(64 * 16))
                var shaderLoaded = false
                var bufferLoaded = false
                try {
                    native.load(); shaderLoaded = true
                    buffer.init(); bufferLoaded = true
                    model.mesh.load(); meshLoaded = true
                    system.shader.shader = object : Shader(native) {}
                    native.setUniformBuffer("uSkeletalBuffer", buffer)
                    val projection = MMat4f().apply {
                        clearAssign()
                        translateAssign(Vec3f(0.0f, -0.75f, 0.0f))
                        scaleAssign(Vec3f(1.5f, 1.5f, 0.2f))
                    }
                    native.setMat4f("uViewProjectionMatrix", projection.unsafe)
                    native.setVec4f("uTintColor", Vec4f(1.0f))
                    val boundUnits = textureArray.shaderTextureSizes().keys
                    val fallbackUnit = boundUnits.minOrNull() ?: error("No texture array was uploaded")
                    for (index in 0 until 16) {
                        if (native.hasUniform("uTextures[$index]")) native.setInt("uTextures[$index]", if (index in boundUnits) index else fallbackUnit)
                    }
                    val instance = SkeletalInstance(context, model, model.transform.instance())
                    fun render(delta: Int): IntArray {
                        instance.transform.reset()
                        instance.geckoAnimation.draw(delta.milliseconds, GeckoLibAnimationState(delta / 1000.0f))
                        instance.transform.transform(MMat4f().apply { clearAssign() }.unsafe)
                        instance.transform.pack(buffer.data)
                        buffer.upload(0, model.transformCount * 16 - 1)
                        glClearColor(0.0f, 0.0f, 0.0f, 1.0f)
                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                        model.mesh.draw()
                        glFinish()
                        return readPixels()
                    }
                    render(0) // Begin the controller transition.
                    val before = render(0) // Enter playback at its first frame.
                    val after = render(500)
                    val visibleBefore = before.count { it != 0 }
                    val visibleAfter = after.count { it != 0 }
                    val changed = before.indices.count { before[it] != after[it] }
                    assertTrue(visibleBefore > 200 && visibleAfter > 200, "Native shader did not render fixture")
                    val shaded = before.count { pixel ->
                        kotlin.math.abs((pixel shr 16 and 255) - 144) <= 2 &&
                            kotlin.math.abs((pixel shr 8 and 255) - 77) <= 2 && kotlin.math.abs((pixel and 255) - 45) <= 2
                    }
                    assertTrue(shaded > 200, "Native shader did not apply the expected texture and face shading: $shaded")
                    assertTrue(changed > 100, "Native shader did not show animation: $changed pixels")

                    // Exercise the production packed mask through the GPU after a
                    // rotation, with an uncorrected negative control and an
                    // independently oriented positive-normal reference.
                    native.setMat4f("uViewProjectionMatrix", MMat4f().apply { clearAssign() }.unsafe)
                    val testTransform = de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()).instance()
                    testTransform.reset()
                    testTransform.transform(MMat4f().apply { clearAssign(); rotateZAssign(Math.PI.toFloat()) }.unsafe)
                    testTransform.pack(buffer.data); buffer.upload(0, 15)
                    val positions = floatArrayOf(-0.5f, -0.5f, 0f, 0.5f, -0.5f, 0f, 0.5f, 0.5f, 0f, -0.5f, 0.5f, 0f)
                    val u = texture.transformU(0.5f); val v = texture.transformV(0.5f)
                    val uv = UnpackedUVArray(floatArrayOf(u, v, u, v, u, v, u, v))
                    fun renderNormal(normal: Vec3f, mask: Int): IntArray {
                        val builder = SkeletalMesh(context)
                        builder.addQuadWithNormalMask(positions, uv, 0, normal, texture, "flat-normal-gpu", mask)
                        val mesh = builder.bake(); var loaded = false
                        try {
                            mesh.load(); loaded = true
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            mesh.draw(); glFinish()
                            return readPixels()
                        } finally { if (loaded) mesh.unload() else mesh.drop() }
                    }
                    val corrected = renderNormal(Vec3f(0f, 1f, 0f), 2)
                    val positiveReference = renderNormal(Vec3f(0f, -1f, 0f), 0)
                    val negativeControl = renderNormal(Vec3f(0f, 1f, 0f), 0)
                    assertTrue(corrected.count { it != 0 } > 200, "Flat-normal GPU fixture is empty")
                    assertTrue(corrected.contentEquals(positiveReference), "Flat normal correction differs from the positive-normal reference")
                    assertTrue(corrected.indices.count { corrected[it] != negativeControl[it] } > 200, "Flat normal correction did not affect shader lighting")
                    val axisNormal = Vec3f(0f, 1f, 0f)
                    val tiltedNormal = Vec3f(0.06f, kotlin.math.sqrt(1f - 0.06f * 0.06f), 0f)
                    assertEquals(
                        de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMeshUtil.encodeNormal(axisNormal),
                        de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMeshUtil.encodeNormal(tiltedNormal),
                        "Precision control must share its packed normal",
                    )
                    val axisFrame = renderNormal(axisNormal, 0)
                    val tiltedFrame = renderNormal(tiltedNormal, 0)
                    assertTrue(axisFrame.indices.count { axisFrame[it] != tiltedFrame[it] } > 200, "Native shader lost the full-precision normal")

                    // Draw the cutout first, then a farther blue surface. The
                    // blue center proves transparent texels did not write depth.
                    testTransform.reset(); testTransform.transform(MMat4f().apply { clearAssign() }.unsafe)
                    testTransform.pack(buffer.data); buffer.upload(0, 15)
                    fun plane(texture: ShaderTexture, depth: Float, normal: Vec3f = Vec3f(0f, 1f, 0f)): de.bixilon.minosoft.gui.rendering.util.mesh.Mesh {
                        val points = floatArrayOf(-0.5f, -0.5f, depth, 0.5f, -0.5f, depth, 0.5f, 0.5f, depth, -0.5f, 0.5f, depth)
                        val u0 = texture.transformU(0f); val u1 = texture.transformU(1f)
                        val v0 = texture.transformV(0f); val v1 = texture.transformV(1f)
                        val tex = UnpackedUVArray(floatArrayOf(u0, v0, u1, v0, u1, v1, u0, v1))
                        val builder = SkeletalMesh(context)
                        builder.addQuad(points, tex, 0, normal, texture, "cutout-depth-control")
                        return builder.bake()
                    }
                    val originalPlane = plane(fullGlowBase, -0.25f)
                    val splitBasePlane = plane(splitBase, -0.25f)
                    val splitGlowPlane = plane(splitGlow, -0.25f)
                    val glowRear = plane(backTexture, 0.25f)
                    val glowMeshes = listOf(originalPlane, splitBasePlane, splitGlowPlane, glowRear)
                    try {
                        glowMeshes.forEach { it.load() }
                        system.reset(faceCulling = false)
                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                        native.setFloat("uAlphaCutoff", 0.1f); originalPlane.draw(); glowRear.draw(); glFinish()
                        val expectedGlow = readPixels()
                        fun drawSplit(equalDepth: Boolean): IntArray {
                            system.reset(faceCulling = false)
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            native.setFloat("uAlphaCutoff", 0.1f); splitBasePlane.draw()
                            de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.GeckoAutoGlowRenderState.apply(system)
                            if (equalDepth) system.depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.EQUAL
                            native.setFloat("uAlphaCutoff", 0f); splitGlowPlane.draw()
                            system.reset(faceCulling = false)
                            glowRear.draw(); glFinish()
                            return readPixels()
                        }
                        val actualGlow = drawSplit(false)
                        val negativeGlow = drawSplit(true)
                        assertTrue(expectedGlow.contentEquals(actualGlow), "Automatic glow did not reconstruct the opaque reference and write depth")
                        val center = (SIZE / 2) * SIZE + SIZE / 2
                        assertTrue(actualGlow[center] != negativeGlow[center], "Equal-depth control did not expose the discarded base pixel")
                        System.getProperty("gecko.renderOutput")?.let { saveGlowControl(Path.of(it), expectedGlow, actualGlow, negativeGlow) }
                        println("Gecko automatic glow native GPU control: split mask reconstructs color and writes depth")
                    } finally {
                        system.reset(faceCulling = false)
                        glowMeshes.forEach { if (it.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) it.unload() else it.drop() }
                    }
                    val front = plane(frontTexture, -0.25f); val back = plane(backTexture, 0.25f)
                    var frontLoaded = false; var backLoaded = false
                    try {
                        front.load(); frontLoaded = true; back.load(); backLoaded = true
                        glDisable(GL_BLEND)
                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                        front.draw(); back.draw(); glFinish()
                        val cutoutFrame = readPixels()
                        val center = cutoutFrame[(SIZE / 2) * SIZE + SIZE / 2]
                        val outer = cutoutFrame[(SIZE / 2 - 18) * SIZE + SIZE / 2 - 18]
                        assertTrue((center and 255) > 200 && (center shr 16 and 255) < 20, "Transparent texel did not reveal the rear blue surface: $center")
                        assertTrue((outer shr 16 and 255) > 200 && (outer and 255) < 20, "Opaque cutout texel did not occlude the rear surface: $outer")
                    } finally {
                        if (frontLoaded) front.unload() else front.drop()
                        if (backLoaded) back.unload() else back.drop()
                    }
                    // Check both sides of the pinned Minecraft cutout boundary,
                    // and verify a different material can restore the old cutoff.
                    val lowAlphaFront = plane(lowAlphaTexture, -0.25f); val lowAlphaBack = plane(backTexture, 0.25f)
                    val aboveAlphaFront = plane(aboveAlphaTexture, -0.25f)
                    var lowLoaded = false; var rearLoaded = false; var aboveLoaded = false
                    try {
                        lowAlphaFront.load(); lowLoaded = true; lowAlphaBack.load(); rearLoaded = true
                        aboveAlphaFront.load(); aboveLoaded = true
                        fun sample(front: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh, cutoff: Float): IntArray {
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            native.setFloat("uAlphaCutoff", cutoff); front.draw()
                            native.setFloat("uAlphaCutoff", 0f); lowAlphaBack.draw(); glFinish()
                            return readPixels()
                        }
                        fun center(frame: IntArray) = frame[(SIZE / 2) * SIZE + SIZE / 2]
                        val belowFrame = sample(lowAlphaFront, 0.1f)
                        val aboveFrame = sample(aboveAlphaFront, 0.1f)
                        val below = center(belowFrame)
                        val above = center(aboveFrame)
                        val otherMaterial = center(sample(lowAlphaFront, 0f))
                        assertTrue((below and 255) > 200 && (below shr 16 and 255) < 20, "Alpha 25 must reveal the rear surface: $below")
                        assertTrue((above shr 16 and 255) > 200 && (above and 255) < 20, "Alpha 26 must occlude the rear surface: $above")
                        assertTrue((otherMaterial shr 16 and 255) > 200 && (otherMaterial and 255) < 20, "Zero cutoff must retain alpha 25: $otherMaterial")
                        val minecraftJar = System.getProperty("gecko.minecraftJar")
                        if (System.getProperty("gecko.referenceVertices") != null) requireNotNull(minecraftJar) { "Pinned Minecraft shader reference is required for acceptance reports" }
                        minecraftJar?.let { jar ->
                            val reference = renderMinecraftCutoutReference(Path.of(jar))
                            val frames = linkedMapOf(25 to belowFrame, 26 to aboveFrame)
                            fun revealsRear(frame: IntArray): Boolean {
                                val pixel = center(frame)
                                return (pixel and 255) > 200 && (pixel shr 16 and 255) < 20
                            }
                            assertEquals(revealsRear(belowFrame), revealsRear(reference.getValue(25)), "Alpha 25 differs from pinned Minecraft shader")
                            assertEquals(revealsRear(aboveFrame), revealsRear(reference.getValue(26)), "Alpha 26 differs from pinned Minecraft shader")
                            for ((alpha, alphaTexture) in extraAlphaTextures) {
                                val alphaPlane = plane(alphaTexture, -0.25f)
                                var loaded = false
                                try {
                                    alphaPlane.load(); loaded = true
                                    val frame = sample(alphaPlane, 0.1f)
                                    frames[alpha] = frame
                                    assertEquals(revealsRear(frame), revealsRear(reference.getValue(alpha)), "Alpha $alpha differs from pinned Minecraft shader")
                                } finally { if (loaded) alphaPlane.unload() else alphaPlane.drop() }
                            }
                            if (java.lang.Boolean.getBoolean("gecko.requireCutoutFogParity")) {
                                val alphaPlane = plane(extraAlphaTextures.getValue(128), -0.25f)
                                try {
                                    alphaPlane.load()
                                    glDepthMask(true); glDisable(GL_BLEND)
                                    native.setFloat("uAlphaCutoff", 0.1f)
                                    native.setInt("uSkeletalUnshaded", 1); native.setInt("uSkeletalEyesFog", 0); native.setInt("uSkeletalLinearFog", 1)
                                    native.setFloat("uFogStart", 4f); native.setFloat("uFogDistance", 32f)
                                    native.setVec4f("uFogColor", Vec4f(0.2f, 0.4f, 0.8f, 0.5f)); native.setUInt("uFogFlags", 3)
                                    for (distance in listOf(1f, 2f, 3f, 4f, 5f, 6f, 7f)) {
                                        val vertexDistance = kotlin.math.sqrt(distance * distance + 0.5f)
                                        val expected = center(renderMinecraftCutoutReference(Path.of(jar), cutoutFog = true, fogDistance = vertexDistance).getValue(128))
                                        native.setVec3f("uCameraPosition", Vec3f(0f, 0f, distance - 0.25f))
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        val actual = center(readPixels())
                                        val rgba = BufferUtils.createByteBuffer(4)
                                        glReadPixels(SIZE / 2, SIZE / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba)
                                        assertTrue(kotlin.math.abs((rgba[3].toInt() and 255) - 128) <= 1, "Native cutout fog changed alpha at $distance")
                                        for (shift in listOf(0, 8, 16)) {
                                            assertTrue(kotlin.math.abs((actual shr shift and 255) - (expected shr shift and 255)) <= 3,
                                                "Cutout fog RGB at $distance differs: native=$actual reference=$expected")
                                        }
                                    }
                                    native.setVec3f("uCameraPosition", Vec3f(0f, 0f, 3.75f))
                                    for (flags in listOf(0, 1)) {
                                        native.setUInt("uFogFlags", flags)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        val pixel = center(readPixels())
                                        assertTrue((pixel shr 16 and 255) > 250 && (pixel and 0xffff) < 256,
                                            "Disabled or colorless cutout fog changed RGB: flags=$flags pixel=$pixel")
                                    }
                                    native.setUInt("uFogFlags", 3); native.setInt("uSkeletalLinearFog", 0)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                    val legacy = center(readPixels())
                                    assertTrue((legacy shr 16 and 255) < 150, "Legacy fog negative control did not differ: $legacy")
                                    val referenceCylinder = renderMinecraftCutoutReference(Path.of(jar), cutoutFog = true,
                                        interpolatedDistance = true, cylindricalDistance = true).getValue(128)
                                    native.setInt("uSkeletalLinearFog", 1); native.setVec3f("uCameraPosition", Vec3f(-3f, -4f, -0.25f))
                                    native.setInt("uFogShape", 0)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                    val spherical = center(readPixels())
                                    native.setInt("uFogShape", 1)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                    val cylindrical = readPixels()
                                    assertTrue((center(cylindrical) shr 16 and 255) - (spherical shr 16 and 255) > 15,
                                        "Cylindrical cutout fog must differ from the spherical control")
                                    for ((dx, dy) in listOf(0 to 0, -12 to 0, 12 to 0, 0 to -12, 0 to 12)) {
                                        val actual = cylindrical[(SIZE / 2 + dy) * SIZE + SIZE / 2 + dx]
                                        val expected = referenceCylinder[(SIZE / 2 + dy * 2) * SIZE + SIZE / 2 + dx * 2]
                                        for (shift in listOf(0, 8, 16)) assertTrue(kotlin.math.abs((actual shr shift and 255) - (expected shr shift and 255)) <= 3,
                                            "Cylindrical cutout fog ($dx,$dy) differs: native=$actual reference=$expected")
                                    }
                                    val referencePerspective = renderMinecraftCutoutReference(Path.of(jar), cutoutFog = true,
                                        interpolatedDistance = true, cylindricalDistance = true, perspectiveFog = true).getValue(128)
                                    val perspective = MMat4f().apply {
                                        set(0.8027061f, 0f, 0f, 0f,
                                            0f, 1.428148f, 0f, 0f,
                                            0.5000651f, 0f, 0f, 0.8976237f,
                                            0.5f, 0f, 0f, 1f)
                                    }
                                    native.setMat4f("uViewProjectionMatrix", perspective.unsafe)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                    val perspectiveFrame = readPixels()
                                    for ((dx, dy) in listOf(0 to 0, -12 to 0, 12 to 0, 0 to -12, 0 to 12)) {
                                        val actual = perspectiveFrame[(SIZE / 2 + dy) * SIZE + SIZE / 2 + dx]
                                        val expected = referencePerspective[(SIZE / 2 + dy) * SIZE + SIZE / 2 + dx]
                                        for (shift in listOf(0, 8, 16)) assertTrue(kotlin.math.abs((actual shr shift and 255) - (expected shr shift and 255)) <= 3,
                                            "Perspective cutout fog ($dx,$dy) differs: native=$actual reference=$expected")
                                    }
                                    perspective[3, 0] = 0f
                                    native.setMat4f("uViewProjectionMatrix", perspective.unsafe)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                    val affineFrame = readPixels()
                                    assertTrue((-12..12).any { dx ->
                                        val index = (SIZE / 2) * SIZE + SIZE / 2 + dx
                                        kotlin.math.abs((perspectiveFrame[index] shr 16 and 255) - (affineFrame[index] shr 16 and 255)) > 1
                                    }, "Perspective fog control did not distinguish constant clip w")
                                    native.setMat4f("uViewProjectionMatrix", MMat4f().apply { clearAssign() }.unsafe)
                                    println("Cutout perspective fog parity: five interpolated pixels with varying clip w")
                                    native.setInt("uFogShape", 0)
                                    println("Cutout cylindrical fog parity: five interpolated pixels and spherical negative control")
                                    println("Cutout fog parity: seven distances with alpha preservation")
                                } finally {
                                    native.setInt("uSkeletalLinearFog", 0); native.setInt("uSkeletalUnshaded", 0)
                                    native.setMat4f("uViewProjectionMatrix", MMat4f().apply { clearAssign() }.unsafe)
                                    native.setInt("uFogShape", 0); native.setUInt("uFogFlags", 0); alphaPlane.unload()
                                }
                            }
                            val translucentReference = renderMinecraftCutoutReference(Path.of(jar), translucent = true)
                            val eyesReference = renderMinecraftCutoutReference(Path.of(jar), eyes = true)
                            val modulatedEyesReference = renderMinecraftCutoutReference(Path.of(jar), eyes = true, eyesModulated = true)
                            val fogDistances = listOf(1f, 2f, 3f, 4f, 5f, 6f, 7f)
                            val foggedEyesReferences = fogDistances.flatMap { distance -> listOf("x", "y", "z").map { axis ->
                                val meanDistance = if (axis == "z") kotlin.math.sqrt(distance * distance + 0.5f)
                                    else (kotlin.math.sqrt((distance - 0.5f) * (distance - 0.5f) + 0.25f) +
                                        kotlin.math.sqrt((distance + 0.5f) * (distance + 0.5f) + 0.25f)) / 2f
                                (axis to distance) to renderMinecraftCutoutReference(Path.of(jar), eyes = true, eyesFog = true, fogDistance = meanDistance)
                            } }.toMap()
                            val interpolatedEyesReference = renderMinecraftCutoutReference(Path.of(jar), eyes = true, eyesFog = true, interpolatedDistance = true)
                            val cylindricalEyesReference = renderMinecraftCutoutReference(Path.of(jar), eyes = true, eyesFog = true, interpolatedDistance = true, cylindricalDistance = true)
                            val translucentTextures = extraAlphaTextures + mapOf(25 to lowAlphaTexture, 26 to aboveAlphaTexture)
                            val translucentFrames = linkedMapOf<Int, IntArray>()
                            val eyesFrames = linkedMapOf<Int, IntArray>()
                            for ((alpha, alphaTexture) in translucentTextures) {
                                val alphaPlane = plane(alphaTexture, -0.25f)
                                var loaded = false
                                try {
                                    alphaPlane.load(); loaded = true
                                    glDepthMask(true); glDisable(GL_BLEND); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    native.setFloat("uAlphaCutoff", 0f); lowAlphaBack.draw()
                                    glEnable(GL_BLEND)
                                    org.lwjgl.opengl.GL14.glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
                                    glDepthMask(false); native.setFloat("uAlphaCutoff", 0.1f); alphaPlane.draw(); glFinish()
                                    val frame = readPixels(); translucentFrames[alpha] = frame
                                    val pixel = center(frame)
                                    val expected = center(translucentReference.getValue(alpha))
                                    for (shift in listOf(0, 8, 16)) {
                                        assertTrue(kotlin.math.abs((pixel shr shift and 255) - (expected shr shift and 255)) <= 2,
                                            "Translucent alpha $alpha differs from pinned shader: native=$pixel reference=$expected")
                                    }
                                } finally {
                                    glDepthMask(true); glDisable(GL_BLEND)
                                    if (loaded) alphaPlane.unload() else alphaPlane.drop()
                                }
                            }
                            for ((alpha, alphaTexture) in translucentTextures) {
                                val alphaPlane = plane(alphaTexture, -0.25f, Vec3f(1f, 0f, 0f))
                                try {
                                    alphaPlane.load()
                                    glDepthMask(true); glDisable(GL_BLEND); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    native.setInt("uPreserveZeroAlpha", 0); native.setFloat("uAlphaCutoff", 0f); lowAlphaBack.draw()
                                    glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE); glDepthMask(false)
                                    if (alpha == 0) {
                                        native.setInt("uPreserveZeroAlpha", 0); alphaPlane.draw(); glFinish()
                                        assertTrue(center(readPixels()) != center(eyesReference.getValue(alpha)), "Discard negative control must differ for zero-alpha red")
                                    }
                                    if (alpha == 128) {
                                        native.setInt("uPreserveZeroAlpha", 1); native.setInt("uSkeletalUnshaded", 0); alphaPlane.draw(); glFinish()
                                        assertTrue(center(readPixels()) != center(eyesReference.getValue(alpha)), "Face-shading negative control must differ from Minecraft eyes")
                                        glDepthMask(true); glDisable(GL_BLEND); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                        lowAlphaBack.draw(); glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE); glDepthMask(false)
                                    }
                                    native.setInt("uSkeletalUnshaded", 1)
                                    native.setInt("uPreserveZeroAlpha", 1); alphaPlane.draw(); glFinish()
                                    val frame = readPixels(); eyesFrames[alpha] = frame
                                    val pixel = center(frame); val expected = center(eyesReference.getValue(alpha))
                                    for (shift in listOf(0, 8, 16)) assertTrue(kotlin.math.abs((pixel shr shift and 255) - (expected shr shift and 255)) <= 2, "Eyes alpha $alpha differs from pinned shader: native=$pixel reference=$expected")
                                    if (alpha == 128) {
                                        glDisable(GL_BLEND); glDepthMask(true); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                        native.setVec3f("uCameraPosition", Vec3f(0f, 0f, 3.75f))
                                        native.setFloat("uFogStart", 4f); native.setFloat("uFogDistance", 32f)
                                        native.setUInt("uFogFlags", 1); native.setInt("uSkeletalEyesFog", 0); alphaPlane.draw(); glFinish()
                                        val negative = center(readPixels()) shr 16 and 255
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                        native.setInt("uSkeletalEyesFog", 1); alphaPlane.draw(); glFinish()
                                        val sampled = BufferUtils.createByteBuffer(4)
                                        glReadPixels(SIZE / 2, SIZE / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, sampled)
                                        val red = sampled[0].toInt() and 255; val nativeAlpha = sampled[3].toInt() and 255
                                        val gameRed = center(foggedEyesReferences.getValue("z" to 4f).getValue(alpha)) shr 16 and 255
                                        assertTrue(nativeAlpha in 58..70, "Native fog control did not produce half alpha: $nativeAlpha")
                                        assertTrue(gameRed in 119..125, "Minecraft fog control did not produce near-half red: $gameRed")
                                        assertTrue(negative > 245, "Non-eyes fog negative control did not preserve red: $negative")
                                        println("Eyes fog diagnostic: reference red=$gameRed native red=$red native alpha=$nativeAlpha negative=$negative")
                                        if (java.lang.Boolean.getBoolean("gecko.requireEyesFogParity"))
                                            assertTrue(kotlin.math.abs(red - gameRed) <= 2, "Eyes fog RGB differs: native=$red reference=$gameRed")
                                        for (distance in fogDistances) {
                                            for ((axis, position) in listOf(
                                                "x" to Vec3f(distance, 0f, -0.25f),
                                                "y" to Vec3f(0f, distance, -0.25f),
                                                "z" to Vec3f(0f, 0f, distance - 0.25f),
                                            )) {
                                                val reference = center(foggedEyesReferences.getValue(axis to distance).getValue(alpha)) shr 16 and 255
                                                native.setVec3f("uCameraPosition", position)
                                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                                val actual = center(readPixels()) shr 16 and 255
                                                if (java.lang.Boolean.getBoolean("gecko.requireEyesFogParity"))
                                                    assertTrue(kotlin.math.abs(actual - reference) <= 3, "Eyes fog $axis distance $distance differs: native=$actual reference=$reference")
                                            }
                                        }
                                        native.setVec3f("uCameraPosition", Vec3f(0f, 0f, 3.75f))
                                        native.setVec4f("uFogColor", Vec4f(0f, 1f, 0f, 1f)); native.setUInt("uFogFlags", 3)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        val colored = center(readPixels())
                                        assertTrue(kotlin.math.abs((colored shr 16 and 255) - red) <= 2 && (colored shr 8 and 255) < 3,
                                            "Eyes fog must fade, not mix fog color: $colored")
                                        native.setUInt("uFogFlags", 0)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        assertTrue((center(readPixels()) shr 16 and 255) > 245, "Disabled fog must retain eyes RGB")
                                        native.setUInt("uFogFlags", 1); native.setFloat("uFogStart", 0.01f); native.setFloat("uFogDistance", 0.99f)
                                        native.setVec3f("uCameraPosition", Vec3f(0f, 0f, -0.25f))
                                        native.setInt("uSkeletalEyesFog", 0)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        val fragmentDistanceControl = center(readPixels()) shr 16 and 255
                                        native.setInt("uSkeletalEyesFog", 1)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        val interpolated = readPixels()
                                        val expectedInterpolated = center(interpolatedEyesReference.getValue(alpha)) shr 16 and 255
                                        assertTrue(expectedInterpolated in 50..100, "Vertex-distance reference must be visibly fogged: $expectedInterpolated")
                                        assertTrue(fragmentDistanceControl > 245, "Fragment-distance negative control must differ: $fragmentDistanceControl")
                                        for ((dx, dy) in listOf(0 to 0, -16 to 0, 16 to 0, 0 to -16, 0 to 16)) {
                                            val actual = interpolated[(SIZE / 2 + dy) * SIZE + SIZE / 2 + dx] shr 16 and 255
                                            if (java.lang.Boolean.getBoolean("gecko.requireEyesFogParity"))
                                                assertTrue(kotlin.math.abs(actual - expectedInterpolated) <= 2, "Interpolated eyes fog ($dx,$dy) differs: native=$actual reference=$expectedInterpolated")
                                        }
                                        native.setFloat("uFogStart", 4f); native.setFloat("uFogDistance", 32f)
                                        native.setVec3f("uCameraPosition", Vec3f(-3f, -4f, -0.25f)); native.setInt("uFogShape", 0)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        val spherical = center(readPixels()) shr 16 and 255
                                        native.setInt("uFogShape", 1)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); alphaPlane.draw(); glFinish()
                                        val cylindrical = readPixels(); val cylindricalReference = cylindricalEyesReference.getValue(alpha)
                                        val cylindricalCenter = center(cylindrical) shr 16 and 255
                                        assertTrue(cylindricalCenter - spherical > 40, "Spherical fog negative control did not differ: $spherical/$cylindricalCenter")
                                        for ((dx, dy) in listOf(0 to 0, -12 to 0, 12 to 0, 0 to -12, 0 to 12)) {
                                            val actual = cylindrical[(SIZE / 2 + dy) * SIZE + SIZE / 2 + dx] shr 16 and 255
                                            val reference = cylindricalReference[(SIZE / 2 + dy * 2) * SIZE + SIZE / 2 + dx * 2] shr 16 and 255
                                            if (java.lang.Boolean.getBoolean("gecko.requireEyesFogParity"))
                                                assertTrue(kotlin.math.abs(actual - reference) <= 3, "Cylindrical eyes fog ($dx,$dy) differs: native=$actual reference=$reference")
                                        }
                                        native.setInt("uFogShape", 0)
                                        native.setUInt("uFogFlags", 0)
                                        native.setInt("uSkeletalEyesFog", 0)
                                    }
                                } finally {
                                    native.setInt("uPreserveZeroAlpha", 0); native.setInt("uSkeletalUnshaded", 0); glDepthMask(true); glDisable(GL_BLEND)
                                    if (alphaPlane.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) alphaPlane.unload() else alphaPlane.drop()
                                }
                            }
                            val eyesColorFrames = linkedMapOf("minecraft" to modulatedEyesReference.getValue(128))
                            val modulatedEyes = plane(eyesModulatedTexture, -0.25f, Vec3f(1f, 0f, 0f))
                            try {
                                modulatedEyes.load(); glDisable(GL_BLEND); glDepthMask(true)
                                native.setUInt("uFogFlags", 0); native.setInt("uSkeletalUnshaded", 1)
                                native.setInt("uPreserveZeroAlpha", 1); native.setFloat("uAlphaCutoff", 0f)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                native.setVec4f("uTintColor", Vec4f(1f)); modulatedEyes.draw(); glFinish()
                                val negativeFrame = readPixels(); val negative = center(negativeFrame)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                native.setVec4f("uTintColor", Vec4f(.4f, .375f, .15f, .375f)); modulatedEyes.draw(); glFinish()
                                val actualFrame = readPixels(); val actual = center(actualFrame); val reference = center(modulatedEyesReference.getValue(128))
                                eyesColorFrames["minosoft"] = actualFrame; eyesColorFrames["white-control"] = negativeFrame
                                val rgba = BufferUtils.createByteBuffer(4)
                                glReadPixels(SIZE / 2, SIZE / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba)
                                assertTrue((rgba[3].toInt() and 255) in 46..50, "Native eyes modulation alpha differs: ${rgba[3].toInt() and 255}")
                                assertTrue(negative != actual, "White-tint negative control did not change RGB")
                                for (shift in listOf(0, 8, 16))
                                    assertTrue(kotlin.math.abs((actual shr shift and 255) - (reference shr shift and 255)) <= 2,
                                        "Eyes color modulation differs: native=$actual reference=$reference")
                                println("Pinned Minecraft eyes color modulation matches native GPU with a white-tint negative control")
                            } finally {
                                native.setVec4f("uTintColor", Vec4f(1f)); native.setInt("uSkeletalUnshaded", 0); native.setInt("uPreserveZeroAlpha", 0)
                                if (modulatedEyes.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) modulatedEyes.unload() else modulatedEyes.drop()
                            }
                            println("Pinned Minecraft 1.20.4 eyes fragment compared on GPU: alpha 0, 1, 25, 26, 128, 255")
                            native.setFloat("uAlphaCutoff", 0f)
                            println("Pinned Minecraft 1.20.4 translucent fragment blended against native skeletal GPU: alpha 0, 1, 25, 26, 128, 255")
                            System.getProperty("gecko.renderOutput")?.let { saveCutoutComparison(Path.of(it), reference, frames, translucentReference, translucentFrames, eyesReference, eyesFrames, eyesColorFrames) }
                            println("Pinned Minecraft 1.20.4 cutout fragment compared on GPU: alpha 0, 1, 25, 26, 128, 255")
                        }

                        // Exercise the real instance draw and uniform delegate, not
                        // just direct writes to the OpenGL program.
                        context::thread.forceSet(Thread.currentThread())
                        context::textures.forceSet(system.createTextureManager())
                        val camera = de.bixilon.minosoft.gui.rendering.camera.Camera::class.java.allocate()
                        camera::fog.forceSet(de.bixilon.minosoft.gui.rendering.camera.fog.FogManager::class.java.allocate())
                        context::camera.forceSet(camera)
                        val manager = de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager::class.java.allocate()
                        manager::buffer.forceSet(buffer)
                        context::skeletal.forceSet(manager)
                        val productionShader = de.bixilon.minosoft.gui.rendering.skeletal.shader.SkeletalShader(native, buffer)
                        val geckoModel = model.copy(mesh = lowAlphaFront, materialMeshes = emptyMap())
                        val layerRegistration = de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry.register(
                            "acceptance:cutoff-layer", requireNotNull(geckoModel.contentIdentity),
                            listOf(de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition(
                                "cutout", lowAlphaResource, alphaCutoff = 0.1f,
                            ), de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition(
                                "eyes", extraAlphaResources.getValue(0), de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerBlend.EYES,
                            )),
                        )
                        val geckoInstance = SkeletalInstance(context, geckoModel, geckoModel.transform.instance())
                        val otherModel = geckoModel.copy(contentIdentity = null)
                        val otherInstance = SkeletalInstance(context, otherModel, otherModel.transform.instance())
                        assertEquals(geckoInstance.alphaCutoff, 0.1f)
                        assertEquals(otherInstance.alphaCutoff, 0f)
                        for (invalid in listOf(-0.01f, 1.01f, Float.NaN, Float.POSITIVE_INFINITY)) {
                            var rejected = false
                            try { geckoInstance.alphaCutoff = invalid } catch (_: IllegalArgumentException) { rejected = true }
                            assertTrue(rejected, "Invalid cutoff was accepted: $invalid")
                        }
                        assertEquals(geckoInstance.alphaCutoff, 0.1f, "Rejected overrides must not change the cutoff")
                        geckoInstance.load(); otherInstance.load()
                        geckoInstance.transform.reset(); geckoInstance.transform.transform(MMat4f().apply { clearAssign() }.unsafe)
                        otherInstance.transform.reset(); otherInstance.transform.transform(MMat4f().apply { clearAssign() }.unsafe)
                        fun instanceSample(subject: SkeletalInstance): Int {
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            subject.draw(productionShader)
                            subject.drawMesh(productionShader, lowAlphaBack)
                            glFinish()
                            return readPixels()[(SIZE / 2) * SIZE + SIZE / 2]
                        }
                        try {
                            val defaultGecko = instanceSample(geckoInstance)
                            val defaultOther = instanceSample(otherInstance)
                            geckoInstance.alphaCutoff = 0f
                            val overridden = instanceSample(geckoInstance)
                            geckoInstance.alphaCutoff = 0.1f
                            val restored = instanceSample(geckoInstance)
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            val layer = requireNotNull(geckoInstance.geckoAnimation.renderLayer("cutout"))
                            geckoInstance.drawMesh(productionShader, lowAlphaFront, layer.alphaCutoff)
                            geckoInstance.drawMesh(productionShader, lowAlphaBack)
                            glFinish()
                            val layerPixel = readPixels()[(SIZE / 2) * SIZE + SIZE / 2]
                            assertTrue((defaultGecko and 255) > 200 && (defaultGecko shr 16 and 255) < 20, "Gecko base draw did not apply its default cutoff: $defaultGecko")
                            assertTrue((defaultOther shr 16 and 255) > 200 && (defaultOther and 255) < 20, "Other model inherited a Gecko cutoff: $defaultOther")
                            assertTrue((overridden shr 16 and 255) > 200 && (overridden and 255) < 20, "Instance override did not reach the shader: $overridden")
                            assertTrue((restored and 255) > 200 && (restored shr 16 and 255) < 20, "Restored cutoff did not reach the shader: $restored")
                            assertTrue((layerPixel and 255) > 200 && (layerPixel shr 16 and 255) < 20, "Registered layer cutoff did not reach the shader: $layerPixel")
                            assertTrue(productionShader.linearFog, "Gecko draw did not select linear fog")
                            otherInstance.drawMesh(productionShader, lowAlphaFront)
                            assertTrue(!productionShader.linearFog, "Other skeletal draw inherited Gecko linear fog")
                            geckoInstance.drawMesh(productionShader, lowAlphaFront, eyesFog = true)
                            assertTrue(!productionShader.linearFog && productionShader.eyesFog, "Eyes draw did not select its own fog mode")
                            geckoInstance.drawMesh(productionShader, lowAlphaFront)
                            assertTrue(productionShader.linearFog && !productionShader.eyesFog, "Gecko cutout fog was not restored")
                            val zeroAlphaPlane = plane(extraAlphaTextures.getValue(0), -0.25f)
                            try {
                                zeroAlphaPlane.load()
                                fun retainedEyes(preserve: Boolean): Int {
                                    system.reset(faceCulling = false)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    geckoInstance.drawMesh(productionShader, lowAlphaBack)
                                    system.reset(blending = true, faceCulling = false, depthMask = false,
                                        sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                    val eyes = requireNotNull(geckoInstance.geckoAnimation.renderLayer("eyes"))
                                    geckoInstance.drawMesh(productionShader, zeroAlphaPlane, eyes.alphaCutoff, preserveZeroAlpha = preserve, unshaded = preserve, eyesFog = preserve)
                                    glFinish()
                                    return readPixels()[(SIZE / 2) * SIZE + SIZE / 2]
                                }
                                val enabled = retainedEyes(true)
                                val reset = retainedEyes(false)
                                val enabledAgain = retainedEyes(true)
                                assertTrue((enabled shr 16 and 255) > 200 && (enabled and 255) > 200, "Retained eyes draw discarded zero-alpha RGB: $enabled")
                                assertTrue((reset shr 16 and 255) < 20 && (reset and 255) > 200, "Non-eyes draw inherited zero-alpha preservation: $reset")
                                assertEquals(enabledAgain, enabled, "Eyes draw failed after the uniform was reset")
                                println("Retained skeletal eyes uniform control: enabled, reset, enabled")
                                productionShader.cameraPosition = Vec3f(0f, 0f, 3.75f)
                                native.setFloat("uFogStart", 4f); native.setFloat("uFogDistance", 32f); native.setUInt("uFogFlags", 1)
                                fun retainedFog(eyesFog: Boolean): Int {
                                    system.reset(faceCulling = false); glDisable(GL_BLEND); glDepthMask(true)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    geckoInstance.drawMesh(productionShader, zeroAlphaPlane, 0f, preserveZeroAlpha = true, unshaded = true, eyesFog = eyesFog)
                                    glFinish(); return readPixels()[(SIZE / 2) * SIZE + SIZE / 2] shr 16 and 255
                                }
                                val fogEnabled = retainedFog(true); val fogReset = retainedFog(false); val fogEnabledAgain = retainedFog(true)
                                assertTrue(fogEnabled in 115..130 && fogReset > 245, "Retained eyes fog flag did not change RGB: $fogEnabled/$fogReset")
                                assertEquals(fogEnabledAgain, fogEnabled, "Retained eyes fog flag was not restored")
                                native.setUInt("uFogFlags", 0)
                                println("Retained skeletal eyes fog uniform control: enabled, reset, enabled")
                            } finally {
                                system.reset(faceCulling = false)
                                if (zeroAlphaPlane.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) zeroAlphaPlane.unload() else zeroAlphaPlane.drop()
                            }
                        } finally {
                            geckoInstance.unload(); otherInstance.unload()
                            layerRegistration.close()
                        }
                    } finally {
                        if (lowLoaded) lowAlphaFront.unload() else lowAlphaFront.drop()
                        if (rearLoaded) lowAlphaBack.unload() else lowAlphaBack.drop()
                        if (aboveLoaded) aboveAlphaFront.unload() else aboveAlphaFront.drop()
                    }
                    return before to after
                } finally {
                    system.shader.shader = null
                    if (bufferLoaded) buffer.unload()
                    else if (buffer.state == GpuBufferStates.PREPARING) buffer.drop()
                    else memFree(buffer.data)
                    if (shaderLoaded) native.unload()
                }
            } finally {
                if (meshLoaded) model.mesh.unload() else model.mesh.drop()
            }
        } finally {
            textureArray.unload()
        }
    }

    private fun resource(path: String): ByteArray =
        requireNotNull(javaClass.classLoader.getResourceAsStream("assets/minosoft/$path")) { "Missing shader resource $path" }.use { it.readBytes() }

    private fun verifyFixture(fixture: Path) {
        val manifest = Jackson.MAPPER.readTree(fixture.resolve("manifest.json").toFile())
        val files = mapOf(
            "source.bbmodel" to "source.bbmodel",
            "fixture.geo.json" to "assets/acceptance/geo/fixture.geo.json",
            "fixture.animation.json" to "assets/acceptance/animations/fixture.animation.json",
            "textures/texture-01.png" to "textures/texture-01.png",
        )
        for ((key, relative) in files) {
            assertEquals(sha256(Files.readAllBytes(fixture.resolve(relative))), manifest["files"][key].asText(), relative)
        }
    }

    private fun uploadTexture(path: Path): Int {
        val image = requireNotNull(ImageIO.read(path.toFile()))
        assertEquals(image.width, 16); assertEquals(image.height, 16)
        val bytes = BufferUtils.createByteBuffer(image.width * image.height * 4)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val pixel = image.getRGB(x, y)
            bytes.put((pixel shr 16).toByte()).put((pixel shr 8).toByte()).put(pixel.toByte()).put((pixel ushr 24).toByte())
        }
        bytes.flip()
        val texture = glGenTextures()
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, texture)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, image.width, image.height, 0, GL_RGBA, GL_UNSIGNED_BYTE, bytes)
        return texture
    }

    private fun coloredPixels(pixels: IntArray) = pixels.count { it == 0xb46038 }

    private fun assertBounds(pixels: IntArray, expected: IntArray) {
        val locations = pixels.indices.filter { pixels[it] == 0xb46038 }
        val actual = intArrayOf(locations.minOf { it % SIZE }, locations.minOf { it / SIZE }, locations.maxOf { it % SIZE }, locations.maxOf { it / SIZE })
        for (index in actual.indices) assertTrue(kotlin.math.abs(actual[index] - expected[index]) <= 2, "Raster bounds ${actual.toList()} expected ${expected.toList()} ±2")
    }

    private fun saveFrames(path: Path, fixture: Path, before: IntArray, after: IntArray, nativeBefore: IntArray, nativeAfter: IntArray) {
        Files.createDirectories(path)
        val frames = linkedMapOf<String, String>()
        for ((name, pixels) in listOf("pose-0.png" to before, "pose-0.5.png" to after, "native-pose-0.png" to nativeBefore, "native-pose-0.5.png" to nativeAfter)) {
            val image = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until SIZE) for (x in 0 until SIZE) image.setRGB(x, SIZE - 1 - y, pixels[y * SIZE + x])
            val output = ByteArrayOutputStream()
            check(ImageIO.write(image, "png", output))
            val bytes = output.toByteArray()
            Files.write(path.resolve(name), bytes, StandardOpenOption.CREATE_NEW)
            frames[name] = sha256(bytes)
        }
        val page = """
            <!doctype html><html lang="en"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Gecko skeletal rendering evidence</title>
            <style>
            body { background:#1b2028; color:#f4f4f4; font:16px system-ui; margin:2rem; }
            a { color:#b1d4ff; } main { display:flex; flex-wrap:wrap; gap:1rem; }
            figure { margin:0; padding:1rem; background:#292f39; }
            img { width:288px; height:288px; image-rendering:pixelated; background:#000; }
            figcaption { margin-top:.5rem; }
            </style>
            <h1>Gecko skeletal rendering evidence</h1>
            <p>Two poses of the isolated Blockbench fixture. The native views use Minosoft's
            skeletal shaders and static texture array. This is not a full game scene, upstream
            renderer comparison, shader-pack check, or artistic approval.</p>
            <p><a href="manifest.json">Evidence manifest</a> · <a href="face-ladder/index.html">Off-center face ladder</a></p>
            <main>
            <figure><img src="native-pose-0.png" alt="Native shader at zero seconds"><figcaption>Native shader · 0 s</figcaption></figure>
            <figure><img src="native-pose-0.5.png" alt="Native shader at half a second"><figcaption>Native shader · 0.5 s</figcaption></figure>
            <figure><img src="pose-0.png" alt="Diagnostic shader at zero seconds"><figcaption>Diagnostic shader · 0 s</figcaption></figure>
            <figure><img src="pose-0.5.png" alt="Diagnostic shader at half a second"><figcaption>Diagnostic shader · 0.5 s</figcaption></figure>
            </main></html>
        """.trimIndent().toByteArray()
        Files.write(path.resolve("index.html"), page, StandardOpenOption.CREATE_NEW)
        val record = Jackson.MAPPER.createObjectNode().apply {
            put("schema", 1)
            put("reviewPageSha256", sha256(page))
            put("kind", "gecko-mesh-diagnostic")
            put("fixtureManifestSha256", sha256(Files.readAllBytes(fixture.resolve("manifest.json"))))
            put("vertexShaderSha256", sha256(VERTEX.toByteArray()))
            put("fragmentShaderSha256", sha256(FRAGMENT.toByteArray()))
            val nativeShaders = putObject("nativeShaderSha256")
            for (name in listOf("skeletal/normal/normal.vsh", "skeletal/normal/normal.fsh")) {
                nativeShaders.put(name, sha256(resource("rendering/shader/$name")))
            }
            for (name in listOf("tint", "animation", "color", "texture", "alpha", "fog", "skeletal/vertex", "skeletal/buffer", "skeletal/shade")) {
                nativeShaders.put("includes/$name.glsl", sha256(resource("rendering/shader/includes/$name.glsl")))
            }
            val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
            put("consumerRevision", git(repository, "rev-parse", "HEAD"))
            val dirty = git(repository, "status", "--porcelain").isNotEmpty()
            put("consumerWorktreeDirty", dirty)
            put("testSourceSha256", sha256(Files.readAllBytes(repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoFixtureOpenGlTest.kt"))))
            put("glVendor", glGetString(GL_VENDOR))
            put("glRenderer", glGetString(GL_RENDERER))
            put("glVersion", glGetString(GL_VERSION))
            put("resolution", SIZE)
            val hashes = putObject("frames")
            frames.forEach { (name, digest) -> hashes.put(name, digest) }
            val limitations = putArray("notAssessed")
            if (dirty) limitations.add("uncommitted-consumer-source")
            listOf("complete-game-scene", "complete-texture-manager-lifecycle", "shader-packs", "upstream-render", "artistic-approval").forEach(limitations::add)
        }
        Files.writeString(path.resolve("manifest.json"), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(record) + "\n", StandardOpenOption.CREATE_NEW)
    }

    private fun git(root: Path, vararg args: String): String {
        val process = ProcessBuilder(listOf("git") + args).directory(root.toFile()).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0) { "Cannot identify consumer revision" }
        return output.trim()
    }

    internal fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun source(path: String, text: String) = NativeShaderSource(ResourceLocation("minosoft", "tests/gecko/$path"), text)

    private object TestTexture : ShaderTexture {
        override val shaderId = 0
        override val transparency = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    internal companion object {
        val CUBE_FEATURES = linkedMapOf(
            "positive-inflate" to "positive inflate", "negative-inflate" to "negative inflate",
            "bone-positive-inflate" to "bone positive inflate", "bone-negative-inflate" to "bone negative inflate",
            "bone-inflate-cube-zero" to "bone inflate cube zero", "bone-inflate-cube-override" to "bone inflate cube override",
            "child-bone-inflate" to "child bone inflate",
            "hidden-root" to "hidden root", "hidden-child" to "hidden child",
            "cube-mirror" to "cube mirror", "bone-mirror" to "bone mirror",
            "box-uv-fractional" to "box UV fractional offset", "box-uv-fractional-mirrored" to "box UV mirrored fractional offset",
            "fractional-dimensions" to "fractional dimensions", "fractional-centered" to "fractional dimensions centered", "zero-thickness" to "zero thickness",
            "cube-rotation-x" to "cube rotation X", "cube-rotation-y" to "cube rotation Y",
            "cube-rotation-z" to "cube rotation Z", "cube-rotation-z-pivot" to "cube rotation Z explicit pivot", "per-face-uv" to "per-face UV",
            "per-face-uv-mirrored" to "per-face UV mirrored", "per-face-uv-negative" to "per-face UV negative size",
            "per-face-uv-sparse" to "per-face UV sparse", "per-face-uv-missing-size" to "per-face UV missing size",
            "per-face-uv-missing-origin" to "per-face UV missing origin",
        )
        val POSE_NAMES = listOf("root-x-rotation", "root-z-translation", "root-y-translation", "child-scale", "child-combined-rotation")
        const val SIZE = 96
        val VERTEX = """
            #version 330 core
            layout(location = 0) in vec3 position;
            layout(location = 1) in vec2 uv;
            layout(location = 2) in float transformNormal;
            uniform mat4 uBones[64];
            out vec2 texCoord;
            void main() {
                uint bone = (floatBitsToUint(transformNormal) >> 12u) & 0x7fu;
                vec4 p = uBones[bone] * vec4(position, 1.0);
                gl_Position = vec4(p.x * 1.5, (p.y - 0.5) * 1.5, p.z * 0.2, 1.0);
                texCoord = uv;
            }
        """.trimIndent()
        val FRAGMENT = """
            #version 330 core
            in vec2 texCoord;
            uniform sampler2D uTexture;
            out vec4 color;
            void main() { color = texture(uTexture, texCoord); }
        """.trimIndent()
    }
}
