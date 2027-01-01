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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoLibParser
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.shader.Shader
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalRenderLayer
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceMeshNormals
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoSequentialCubePositionMatrix
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoSequentialMeshPositionMatrices
import de.bixilon.minosoft.gui.rendering.skeletal.instance.drawGeckoLocalPositionMesh
import de.bixilon.minosoft.gui.rendering.skeletal.instance.drawGeckoLocalPositionLitMesh
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMesh
import de.bixilon.minosoft.gui.rendering.system.base.buffer.GpuBufferStates
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShaderSource
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.opengl.texture.OpenGlTextureArray
import de.bixilon.minosoft.gui.rendering.system.opengl.vendor.OpenGlVendor
import de.bixilon.minosoft.gui.rendering.system.window.glfw.OpenGlContextRequest
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.test.ITUtil.allocate
import de.bixilon.minosoft.util.json.Jackson
import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWErrorCallback
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL15.glGetBufferSubData
import org.lwjgl.opengl.GL30.*
import org.lwjgl.opengl.GL31.GL_UNIFORM_BUFFER
import org.lwjgl.system.MemoryUtil.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.seconds
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.*
import de.bixilon.minosoft.data.entities.entities.animal.Pig
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil
import de.bixilon.minosoft.gui.rendering.entities.renderer.EntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalFeature
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityLayer
import de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager
import de.bixilon.minosoft.gui.rendering.skeletal.shader.SkeletalShader
import de.bixilon.minosoft.modding.loader.fabric.FabricMetadata
import de.bixilon.minosoft.modding.loader.fabric.FabricModProbe
import de.bixilon.minosoft.modding.loader.fabric.FabricRegistrationScope
import de.bixilon.minosoft.modding.loader.fabric.NaturalistCompatibilityAdapter
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.session.SessionDataPackManager
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader

/** Native shader captures are diagnostic evidence, not a Minecraft framebuffer comparison. */
class GeckoCandidateRenderTest {
    @Test
    fun `candidate neutral views use the native skeletal shader`() {
        val candidate = Path.of(System.getProperty("gecko.candidate") ?: throw SkipException("No candidate supplied"))
        val output = Path.of(requireNotNull(System.getProperty("gecko.candidateRenderOutput")))
        require(!Files.exists(output)) { "Candidate render output already exists" }
        val manifestBytes = bounded(candidate.resolve("manifest.json"))
        val manifest = Jackson.MAPPER.readTree(manifestBytes)
        require(manifest["schema"]?.asInt() == 1)
        val textures = manifest["textures"]
        if (textures == null || !textures.isArray || textures.size() != 1) throw SkipException("Native capture currently requires exactly one texture")
        val textureEntry = textures[0]
        val texturePath = textureEntry["path"]?.asText() ?: error("Missing texture path")
        require(Regex("textures/texture-[0-9]{2}\\.png").matches(texturePath))
        val naturalistModel = when (System.getProperty("gecko.naturalistFixture")) { "true" -> "firefly"; "alligator" -> "alligator"; else -> null }
        val naturalist = naturalistModel != null
        if (naturalist) require(manifest["sourceKind"]?.asText() == "pinned-naturalist-$naturalistModel" && manifest["sourceJarSha512"]?.asText() == "de03e454b3f06769c62a981f800952bc2e13d9879532238f657de4b175ff19b46b3b8729ec9be1dd7551dbc8780740ebd089e771b67a030c6f5987c353ca7f9a")
        val names = (if (naturalist) emptyList() else listOf("source.bbmodel")) + listOf("fixture.geo.json", "fixture.animation.json", texturePath) + when (naturalistModel) { "alligator" -> listOf("glowmask.png"); "firefly" -> listOf("glow.png"); else -> emptyList() }
        val files = names.associateWith { name ->
            bounded(candidate.resolve(name)).also { require(hash(it) == manifest["files"]?.get(name)?.asText()) { "Hash mismatch: $name" } }
        }
        val width = textureEntry["width"]?.asInt() ?: 0
        val height = textureEntry["height"]?.asInt() ?: 0
        val png = files.getValue(texturePath)
        require(width in 1..2048 && height in 1..2048 && png.size >= 24 && png.copyOfRange(0, 8).contentEquals(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))) { "Invalid PNG header or dimensions" }
        val dimensions = java.nio.ByteBuffer.wrap(png, 16, 8)
        require(dimensions.int == width && dimensions.int == height) { "PNG dimensions differ from manifest" }
        val image = ImageIO.read(png.inputStream()) ?: error("Invalid candidate PNG")
        require(image.width == width && image.height == height)
        val parser = GeckoLibParser()
        val source = ResourceLocation("acceptance", "geo/fixture.geo.json")
        val models = parser.parseGeometry(source, files.getValue("fixture.geo.json").inputStream()).models
        if (models.size != 1) throw SkipException("Native capture currently requires exactly one geometry")
        val animations = parser.parseAnimations(ResourceLocation("acceptance", "animations/fixture.animation.json"), files.getValue("fixture.animation.json").inputStream())
        val binding = SkeletalModelBinder.bind(parser.attachAnimations(models.single(), animations))
        val authoredTimes = if (System.getProperty("gecko.sheetKeys") == "true") {
            require(System.getProperty("gecko.sheetFront") in setOf("0", "180") &&
                System.getProperty("gecko.candidateVertices") == null && !naturalist) {
                "Authored key views require the native-only character sheet profile"
            }
            GeckoCandidateAuthoredKeys.times(files.getValue("source.bbmodel"), animations.keys)
        } else emptyMap()
        val mirrorControl = if (naturalist) null else GeckoInheritedMirrorControl.derive(files.getValue("fixture.geo.json"))
        val mirrorBinding = mirrorControl?.let {
            val alternate = parser.parseGeometry(source, it.geometry.inputStream()).models.single()
            SkeletalModelBinder.bind(parser.attachAnimations(alternate, animations))
        }
        if (binding.model.textures.size != 1) throw SkipException("Native capture currently requires exactly one material")
        val callback = GLFWErrorCallback.createPrint(System.err).set()
        var window = NULL
        var initialized = false
        try {
            check(glfwInit()) { "GLFW initialization failed" }; initialized = true
            glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            for (request in OpenGlContextRequest.candidates(isMac = PlatformInfo.OS == OSTypes.MAC, preferQuads = false)) {
                glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, request.major); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, request.minor)
                glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
                glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, if (PlatformInfo.OS == OSTypes.MAC) GLFW_TRUE else GLFW_FALSE)
                window = glfwCreateWindow(SIZE, SIZE, "Candidate Gecko acceptance", NULL, NULL)
                if (window != NULL) break
            }
            check(window != NULL) { "OpenGL context creation failed" }
            glfwMakeContextCurrent(window); GL.createCapabilities()
            capture(binding, files.getValue(texturePath), output, hash(manifestBytes), files.mapValues { hash(it.value) }, files["glowmask.png"], files["glow.png"], files.getValue("fixture.geo.json"), files.getValue("fixture.animation.json"), mirrorControl, mirrorBinding, authoredTimes)
        } finally {
            GL.setCapabilities(null)
            if (window != NULL) glfwDestroyWindow(window)
            if (initialized) glfwTerminate()
            glfwSetErrorCallback(null); callback.free()
        }
    }

    private fun capture(binding: de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinding, textureBytes: ByteArray, output: Path, manifestHash: String, inputHashes: Map<String, String>, glowMaskBytes: ByteArray?, fireflyGlowBytes: ByteArray?, geometryBytes: ByteArray, animationBytes: ByteArray, mirrorControl: GeckoInheritedMirrorControl.Result?, mirrorBinding: de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinding?, authoredTimes: Map<String, List<Double>>) {
        val context = RenderContext::class.java.allocate()
        val system = OpenGlRenderSystem(context, log = false)
        context::system.forceSet(system)
        system::vendor.forceSet(OpenGlVendor.of(requireNotNull(glGetString(GL_VENDOR)).lowercase()))
        context::session.forceSet(SessionTestUtil.createSession())
        context::profile.forceSet(context.session.profiles.rendering)
        val experimentalGameDepth = System.getProperty("gecko.experimentalGameDepth") == "true"
        val fullViewport = GeckoViewportControl.fromProperties()
        val waveUvProbe = System.getProperty("gecko.experimentalWaveUvProbe") == "true"
        require(!waveUvProbe || fullViewport != null && !experimentalGameDepth) { "Wave UV probe requires the full-viewport native shader control" }
        val experimentalGuiScale = System.getProperty("gecko.experimentalGuiScale", "4.0").toFloat()
        val experimentalGuiModelScale = System.getProperty("gecko.experimentalGuiModelScale")?.toFloat()
        val experimentalGuiUlpBias = System.getProperty("gecko.experimentalGuiUlpBias", "0").toInt()
        require(experimentalGuiUlpBias in -1..1)
        require(experimentalGuiModelScale == null || experimentalGuiModelScale.isFinite() && experimentalGuiModelScale in 0.01f..10000f)
        require(experimentalGuiScale.isFinite() && experimentalGuiScale in 0.5f..16f)
        val assets = MemoryAssetsManager()
        for (name in listOf("tint", "animation", "color", "texture", "alpha", "fog", "skeletal/vertex", "skeletal/buffer", "skeletal/shade")) {
            val path = "rendering/shader/includes/$name.glsl"
            var source = resource(path)
            if (experimentalGameDepth && name == "skeletal/vertex") {
                val original = source.decodeToString()
                val marker = "gl_Position = uViewProjectionMatrix * position;"
                require(original.contains(marker))
                val diagnostic = """uniform float uReferenceGuiModelScale;
uniform mat4 uReferenceProjection;
uniform mat4 uReferenceModelView;
uniform int uReferenceGuiUlpBias;
""" + original.replace(marker, """
                    gl_Position = uViewProjectionMatrix * position;
                    float guiDepth = 100.0 + uReferenceGuiModelScale * (position.z - 0.5);
                    if (guiDepth > 0.0 && uReferenceGuiUlpBias != 0) guiDepth = intBitsToFloat(floatBitsToInt(guiDepth) + uReferenceGuiUlpBias);
                    vec4 gameClip = uReferenceProjection * uReferenceModelView * vec4(0.0, 0.0, guiDepth, 1.0);
                    gl_Position.z = gameClip.z;
                """.trimIndent())
                source = diagnostic.toByteArray()
            }
            assets.push(ResourceLocation("minosoft", path), source)
        }
        val textureResource = ResourceLocation("acceptance", "textures/candidate.png")
        assets.push(textureResource, textureBytes); context.session.assets.add(assets)
        val layerControlResource = ResourceLocation("acceptance", "textures/layer-control.png")
        val layerControlBytes = if (System.getProperty("gecko.triggerApiControl") == "true") {
            val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
            bounded(repository.resolve("acceptance/geckolib-reference-client/src/main/resources/assets/gecko_reference/textures/entity/layer-control.png"))
                .also { assets.push(layerControlResource, it) }
        } else null
        val fireflyGlowResource = ResourceLocation("acceptance", "textures/firefly-glow.png")
        fireflyGlowBytes?.let { assets.push(fireflyGlowResource, it) }
        val glowReference = glowMaskBytes?.let {
            val root = Path.of(requireNotNull(System.getProperty("gecko.naturalistAlligatorGlowOutput")))
            val manifest = Jackson.MAPPER.readTree(bounded(root.resolve("manifest.json")))
            require(manifest["baseSha256"]?.asText() == hash(textureBytes) && manifest["maskSha256"]?.asText() == hash(it))
            val base = bounded(root.resolve("upstream-base.png")); val glow = bounded(root.resolve("upstream-glow.png"))
            require(manifest["upstreamBaseSha256"]?.asText() == hash(base) && manifest["upstreamGlowSha256"]?.asText() == hash(glow))
            assets.push(ResourceLocation("acceptance", "textures/candidate_glowmask.png"), it)
            assets.push(ResourceLocation("acceptance", "textures/upstream-glow-base.png"), base)
            assets.push(ResourceLocation("acceptance", "textures/upstream-glow-layer.png"), glow)
            hash(bounded(root.resolve("manifest.json")))
        }
        val textureArray = OpenGlTextureArray(system, async = false, mipmaps = 0)
        var featureRegistration: AutoCloseable? = null
        var featureParser: AutoCloseable? = null
        var featureLoader: ModelLoader? = null
        try {
            if (fireflyGlowBytes != null) {
                assets.push(ResourceLocation("naturalist", "geo/entity/firefly.geo.json"), geometryBytes)
                assets.push(ResourceLocation("naturalist", "animations/firefly.rp_anim.json"), animationBytes)
                assets.push(ResourceLocation("naturalist", "textures/entity/firefly/firefly.png"), textureBytes)
                assets.push(ResourceLocation("naturalist", "textures/entity/firefly/glow.png"), fireflyGlowBytes)
                val metadata = FabricMetadata("naturalist", "5.0.0-pre.4", "Naturalist", "*", setOf("main", "client"), emptyMap(), emptySet(), 2, null,
                    listOf("META-INF/jars/midnightlib-1.5.3-fabric.jar", "META-INF/jars/cloth-config-fabric-13.0.138-fabric.jar"), "acceptance-snapshot")
                val scope = FabricRegistrationScope(); featureRegistration = scope
                NaturalistCompatibilityAdapter.activate(FabricModProbe(metadata, emptySet(), NaturalistCompatibilityAdapter), scope)
                featureParser = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
                val dataPacks = SessionDataPackManager(); context.session::dataPacks.forceSet(dataPacks)
                val textureManager = system.createTextureManager()
                textureManager::static.forceSet(textureArray)
                context::textures.forceSet(textureManager)
                context.session.contentFidelity.reload { ContentFidelityLoader(context.session.assets, dataPacks).prepare() }
                val loader = ModelLoader(context); featureLoader = loader
                context::models.forceSet(loader)
                loader.skeletal.registerContentFidelity(); loader.skeletal.load(SimpleLatch(0))
            }
            val texture = textureArray.create(textureResource, mipmaps = false)
            val layerControlTexture = layerControlBytes?.let { textureArray.create(layerControlResource, mipmaps = false) }
            val fireflyGlowTexture = fireflyGlowBytes?.let { textureArray.create(fireflyGlowResource, mipmaps = false) }
            val glowTextures = if (glowReference != null) {
                listOf(
                    textureArray.create(ResourceLocation("acceptance", "textures/local-glow-base.png"), false, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader(textureResource, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.BASE)),
                    textureArray.create(ResourceLocation("acceptance", "textures/local-glow-layer.png"), false, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader(textureResource, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.GLOW)),
                    textureArray.create(ResourceLocation("acceptance", "textures/upstream-glow-base.png"), false),
                    textureArray.create(ResourceLocation("acceptance", "textures/upstream-glow-layer.png"), false),
                )
            } else null
            textureArray.load(null); textureArray.upload(null)
            featureLoader?.skeletal?.bake(SimpleLatch(0))
            val model = binding.model.bake(mapOf(binding.defaultMaterial to texture), SkeletalMesh(context), buildPreview = true)
            if (System.getProperty("gecko.scaleGeometryOnly") == "true") {
                val excluded = binding.model.bake(mapOf(binding.defaultMaterial to texture), SkeletalMesh(context),
                    excludedMaterials = setOf(binding.defaultMaterial), buildPreview = false)
                try { require(excluded.geckoFaceNormalSources.isEmpty()) { "Excluded faces retained normal sources" } }
                finally { excluded.retire() }
            }
            val layerControlModel = layerControlTexture?.let { binding.model.bake(mapOf(binding.defaultMaterial to it), SkeletalMesh(context), buildPreview = false) }
            val mirrorModel = mirrorBinding?.let { it.model.bake(mapOf(it.defaultMaterial to texture), SkeletalMesh(context), buildPreview = false) }
            val fireflyGlowModel = fireflyGlowTexture?.let { binding.model.bake(mapOf(binding.defaultMaterial to it), SkeletalMesh(context), buildPreview = false) }
            val glowModels = glowTextures?.take(2)?.map { binding.model.bake(mapOf(binding.defaultMaterial to it), SkeletalMesh(context), buildPreview = false) }
            val diagnosticReference = System.getProperty("gecko.candidateVertices")?.let { Files.isRegularFile(Path.of(it)) } == true
            val gpuBuffer = if (diagnosticReference) model.mesh.buffer as de.bixilon.minosoft.gui.rendering.system.opengl.buffer.vertex.OpenGlVertexBuffer else null
            val rawVertices = gpuBuffer?.data?.data?.duplicate()?.let { data -> FloatArray(data.remaining()).also(data::get) }
            val rawIndices = gpuBuffer?.index?.data?.duplicate()?.let { data -> IntArray(data.remaining()).also(data::get) }
            fun flippedDiagonal(firstOffset: Int): Boolean {
                val vertex = firstOffset / model.mesh.buffer.struct.floats
                require(vertex % 4 == 0)
                val indices = requireNotNull(rawIndices)
                return when (model.mesh.buffer.primitive) {
                    de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes.TRIANGLE -> {
                        val index = vertex / 4 * 6
                        require(indices[index] == vertex && indices[index + 1] == vertex + 3 && indices[index + 2] in listOf(vertex + 1, vertex + 2))
                        indices[index + 2] == vertex + 1
                    }
                    de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes.QUAD -> {
                        val index = vertex / 4 * 4
                        require(indices[index] in listOf(vertex, vertex + 1))
                        indices[index] == vertex + 1
                    }
                    else -> error("Unsupported skeletal primitive")
                }
            }
            var meshLoaded = false
            try {
                // FORGE-12. Native sheet captures can fill a 16-bit vertex range.
                val sheetProfile = System.getProperty("gecko.sheetFront") in setOf("0", "180") &&
                    System.getProperty("gecko.candidateVertices") == null
                val quadLimit = if (sheetProfile) 16_383 else 4096
                if (model.transformCount > 64 || model.preview.quads.size !in 1..quadLimit) {
                    throw SkipException("Candidate exceeds capture limits (${model.transformCount}/64 transforms, ${model.preview.quads.size}/$quadLimit quads)")
                }
                require(mirrorModel == null || mirrorModel.transformCount == model.transformCount) { "Mirror control hierarchy differs" }
                if (model.neutralAnimations.size > 16) throw SkipException("Candidate exceeds the 16 animation capture limit")
                val vertex = "rendering/shader/skeletal/normal/normal.vsh"
                val fragment = "rendering/shader/skeletal/normal/normal.fsh"
                fun source(path: String) = NativeShaderSource(ResourceLocation("minosoft", path), resource(path).decodeToString())
                val native = system.shader.createGraphics(vertex = source(vertex), tessellationControl = null, tessellationEvaluation = null, geometry = null, fragment = source(fragment), patchVertices = null)
                native.defines["TRANSFORMS"] = 64
                val buffer = system.createFloatUniformBuffer(memAllocFloat(64 * 16))
                var shaderLoaded = false; var bufferLoaded = false
                var diagnosticFramebuffer = 0; var diagnosticColor = 0; var diagnosticDepth = 0
                var scaleFramebuffer = 0; var scaleColor = 0; var scaleDepth = 0
                var scaleViewportFramebuffer = 0; var scaleViewportColor = 0; var scaleViewportDepth = 0
                var minecraftEyes: MinecraftEyesReference? = null
                var normalProbe: GeckoNormalPrecisionProbe? = null
                var packedLightProbe: GeckoPackedLightProbe? = null
                try {
                    native.load(); shaderLoaded = true
                    buffer.init(); bufferLoaded = true
                    model.mesh.load(); meshLoaded = true
                    mirrorModel?.mesh?.load()
                    layerControlModel?.mesh?.load()
                    fireflyGlowModel?.mesh?.load()
                    glowModels?.forEach { it.mesh.load() }
                    system.shader.shader = object : Shader(native) {}
                    native.setUniformBuffer("uSkeletalBuffer", buffer); native.setVec4f("uTintColor", Vec4f(1.0f))
                    val featureModel = featureLoader?.let { loader ->
                        val name = requireNotNull(loader.skeletal.contentModel(ResourceLocation("naturalist", "firefly")))
                        requireNotNull(loader.skeletal[name]).also { loaded ->
                            require(loaded.geckoRenderLayers.keys == setOf("glow_unlit", "glow_lit"))
                            require(loaded.transformCount == model.transformCount)
                            loaded.load()
                        }
                    }
                    val featureRenderer = featureModel?.let {
                        val entities = EntityRendererTestUtil.create()
                        context::camera.forceSet(entities.context.camera)
                        context::thread.forceSet(Thread.currentThread())
                        val manager = SkeletalManager::class.java.allocate()
                        manager::buffer.forceSet(buffer)
                        manager::shader.forceSet(SkeletalShader(native, buffer))
                        context::skeletal.forceSet(manager)
                        val proxy = with(EntityRendererTestUtil) { entities.createEntity(Pig) }
                        entities::context.forceSet(context)
                        object : EntityRenderer<Pig>(entities, proxy) {}
                    }
                    if (fireflyGlowBytes != null) {
                        minecraftEyes = MinecraftEyesReference(Path.of(requireNotNull(System.getProperty("gecko.minecraftJar"))), fireflyGlowBytes, textureBytes)
                    }
                    if (diagnosticReference) normalProbe = GeckoNormalPrecisionProbe(resource("rendering/shader/includes/skeletal/shade.glsl").decodeToString())
                    native.setFloat("uAlphaCutoff", 0.1f) // Default GeckoLib entity cutout; overrides are not inferred from the export.
                    val units = textureArray.shaderTextureSizes().keys
                    val fallback = units.minOrNull() ?: error("No texture array uploaded")
                    for (i in 0 until 16) if (native.hasUniform("uTextures[$i]")) native.setInt("uTextures[$i]", if (i in units) i else fallback)
                    val probeView = if (waveUvProbe) "clip-2-sample-2.png" else if (System.getProperty("gecko.scaleGeometryOnly") == "true" && experimentalGameDepth) "clip-12-sample-3.png" else if (System.getProperty("gecko.scaleSafeReference") == "true") "clip-13-sample-2.png" else when (System.getProperty("gecko.naturalistFixture")) {
                        "alligator" -> "clip-2-sample-1.png"
                        "true" -> "clip-1-sample-2.png"
                        else -> "yaw-270.png"
                    }
                    val sheetFront = System.getProperty("gecko.sheetFront")?.toInt()
                    require(sheetFront == null || sheetFront == 0 || sheetFront == 180)
                    val yaws = if (sheetFront != null || System.getProperty("gecko.naturalistFixture") == "true") (0 until 360 step 45).toList() else listOf(0, 90, 180, 270)
                    val views = yaws.map { GeckoCaptureView("yaw-$it.png", "Neutral pose, yaw $it°", it) }.toMutableList()
                    model.neutralAnimations.toSortedMap().entries.forEachIndexed { index, (name, clip) ->
                        val times = if (sheetFront != null) List(8) { clip.lengthSeconds * it / 8f }
                            else if (System.getProperty("gecko.naturalistFixture") in setOf("true", "alligator")) listOf(0f, 0.017f, 0.037f, 0.11f) else listOf(0.0f, clip.lengthSeconds * 0.25f, clip.lengthSeconds * 0.5f, clip.lengthSeconds * 0.75f).distinct()
                        times.forEachIndexed { sample, time ->
                            views += GeckoCaptureView("clip-${index + 1}-sample-${sample + 1}.png", "$name at $time s, yaw ${sheetFront ?: 0}°", sheetFront ?: 0, name, time)
                        }
                        authoredTimes[name]?.forEachIndexed { key, time ->
                            views += GeckoCaptureView("clip-${index + 1}-key-${key + 1}.png", "$name at authored $time s, yaw $sheetFront°", requireNotNull(sheetFront), name, authoredSeconds = time)
                        }
                    }
                    val partialScaleReference = System.getProperty("gecko.scaleSafeReference") == "true"
                    val scaleGeometryOnly = System.getProperty("gecko.scaleGeometryOnly") == "true"
                    require(!scaleGeometryOnly || partialScaleReference)
                    val scaleDepthExperiment = scaleGeometryOnly && experimentalGameDepth && fullViewport != null
                    val genericLocalExperiment = System.getProperty("gecko.experimentalLocalPositions") == "true"
                    val previewReferenceCheck = System.getProperty("gecko.previewReferenceCheck") == "true"
                    require(!previewReferenceCheck || diagnosticReference && !partialScaleReference)
                    require(!genericLocalExperiment || experimentalGameDepth && fullViewport != null && !scaleGeometryOnly && diagnosticReference && System.getProperty("gecko.unshadedControl") == "true")
                    val scaleViewportWidth = System.getProperty("gecko.scaleViewportWidth")
                    val scaleViewportHeight = System.getProperty("gecko.scaleViewportHeight")
                    require((scaleViewportWidth == null) == (scaleViewportHeight == null))
                    require(scaleViewportWidth == null || scaleGeometryOnly)
                    val scaleViewport = scaleViewportWidth?.let { GeckoViewportControl(it.toInt(), requireNotNull(scaleViewportHeight).toInt()) }
                    if (scaleGeometryOnly) {
                        require(model.geckoFaceNormalSources.size == 12) { "Scale fixture must retain twelve base-mesh normal sources" }
                        val jar = Path.of(requireNotNull(System.getProperty("gecko.scaleMinecraftJar")))
                        require(hash(Files.readAllBytes(jar)) == "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21")
                        val light = java.util.zip.ZipFile(jar.toFile()).use { zip ->
                            zip.getInputStream(requireNotNull(zip.getEntry("assets/minecraft/shaders/include/light.glsl"))).use { it.readBytes() }
                        }
                        require(hash(light) == "de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d")
                        packedLightProbe = GeckoPackedLightProbe(light.decodeToString())
                    }
                    val excludedScaleFrames = mutableListOf<String>()
                    var scalePackedNormals: com.fasterxml.jackson.databind.JsonNode? = null
                    val referencePath = System.getProperty("gecko.candidateVertices")?.let(Path::of)
                    val referenceBytes = referencePath?.takeIf(Files::isRegularFile)?.let(::bounded)
                    require(!partialScaleReference || referenceBytes != null) { "Partial scale review requires its tagged reference capture" }
                    val quadStageBytes = System.getProperty("gecko.scaleQuadInputs")?.let { path ->
                        require(scaleDepthExperiment) { "Quad matrix replay requires the experimental scale-depth capture" }
                        bounded(Path.of(path)).also { bytes ->
                            val stage = Jackson.MAPPER.readTree(bytes)
                            require(stage["schema"]?.asInt() == 1 && stage["view"]?.asText() == probeView &&
                                stage["referenceSha256"]?.asText() == hash(requireNotNull(referenceBytes)) && stage["faces"]?.size() == 12)
                        }
                    }
                    val reference = referenceBytes?.let { bytes ->
                        val data = Jackson.MAPPER.readTree(bytes)
                        val expectedKind = if (partialScaleReference) "geckolib-scale-ladder-reference" else "geckolib-candidate-renderer-vertices"
                        require(data["schema"]?.asInt() == 1 && data["kind"]?.asText() == expectedKind) { "Strict candidate rendering requires a complete finite reference capture; tagged scale-ladder diagnostics are not visual parity evidence" }
                        if (partialScaleReference) {
                            if (scaleGeometryOnly) scalePackedNormals = requireNotNull(data["packedNormals"])
                            require(inputHashes["fixture.geo.json"] == "7a6f092fc98e9a7cc9a22afe3046a5807529b339f1a03db8302bd45792361c7c" &&
                                inputHashes["fixture.animation.json"] == "c03b641c09edcdaae06786b9340e2bff5cf576c1f10a81d56c4e6069c316ae3b" && model.neutralAnimations.size == 16)
                            val info = requireNotNull(data["frameInfo"])
                            require(info.isObject && info.fieldNames().asSequence().toSet() == views.map { it.file }.toSet())
                            for (view in views) {
                                val entry = requireNotNull(info[view.file])
                                require(entry["safeForStandardReferenceRenderer"]?.isBoolean == true)
                                if (!entry["safeForStandardReferenceRenderer"].asBoolean()) excludedScaleFrames += view.file
                            }
                            require(excludedScaleFrames.isNotEmpty())
                        }
                        require(data["candidateManifestSha256"]?.asText() == manifestHash && data["geometrySha256"]?.asText() == inputHashes["fixture.geo.json"] && data["animationSha256"]?.asText() == inputHashes["fixture.animation.json"]) { "Reference vertices belong to different candidate bytes" }
                        require(data["geckoSha512"]?.asText() == "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568" && data["minecraftSha256"]?.asText() == "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21") { "Unexpected reference artifacts" }
                        val result = requireNotNull(data["frames"]).deepCopy<com.fasterxml.jackson.databind.node.ObjectNode>()
                        require(result.isObject && result.fieldNames().asSequence().toSet() == views.map { it.file }.toSet()) { "Reference views differ from candidate views" }
                        if (partialScaleReference && !scaleGeometryOnly) views.removeAll { it.file in excludedScaleFrames }
                        if (scaleGeometryOnly) for (name in excludedScaleFrames) {
                            // The unshaded control never uses normals for color. Replace only
                            // unsafe inputs to keep non-finite values out of the GPU mesh.
                            result[name].forEach { row ->
                                val array = row as com.fasterxml.jackson.databind.node.ArrayNode
                                for (axis in 5..7) array.set(axis, 0f)
                            }
                        }
                        for (view in views) {
                            val rows = requireNotNull(result[view.file])
                            require(rows.isArray && rows.size() in 4..1536 && rows.size() % 4 == 0)
                            rows.forEach { row -> require(row.isArray && row.size() == 8 && row.all { it.isNumber && it.floatValue().isFinite() && kotlin.math.abs(it.floatValue()) <= 1_000_000f }) }
                        }
                        result
                    }
                    val renderEvidence = GeckoCandidateCaptureRenderEvidence()
                    val frames = renderEvidence.frames
                    var fireflyEntityStream = renderEvidence.fireflyEntityStream
                    val bounds = renderEvidence.bounds
                    if (experimentalGameDepth || fullViewport != null) {
                        diagnosticFramebuffer = glGenFramebuffers(); diagnosticColor = glGenTextures(); diagnosticDepth = glGenRenderbuffers()
                        glBindFramebuffer(GL_FRAMEBUFFER, diagnosticFramebuffer)
                        glBindTexture(GL_TEXTURE_2D, diagnosticColor)
                        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, fullViewport?.width ?: SIZE, fullViewport?.height ?: SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
                        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, diagnosticColor, 0)
                        glBindRenderbuffer(GL_RENDERBUFFER, diagnosticDepth)
                        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT32F, fullViewport?.width ?: SIZE, fullViewport?.height ?: SIZE)
                        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, diagnosticDepth)
                        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "Experimental game-depth FBO is incomplete" }
                        glDepthFunc(GL_LEQUAL)
                    }
                    glViewport(0, 0, fullViewport?.width ?: SIZE, fullViewport?.height ?: SIZE); glEnable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE)
                    val isolationDepthFunction = glGetInteger(GL_DEPTH_FUNC)
                    val isolationFramebuffer = glGetInteger(GL_FRAMEBUFFER_BINDING)
                    val isolationDepthBits = glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER,
                        if (isolationFramebuffer == 0) GL_DEPTH else GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE)
                    val isolationDepthType = glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER,
                        if (isolationFramebuffer == 0) GL_DEPTH else GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE)
                    var scaleDepthBits = 0; var scaleDepthType = 0
                    if (scaleGeometryOnly && !scaleDepthExperiment) {
                        require(fullViewport == null && !experimentalGameDepth)
                        val previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D)
                        val previousRenderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING)
                        scaleFramebuffer = glGenFramebuffers(); scaleColor = glGenTextures(); scaleDepth = glGenRenderbuffers()
                        glBindFramebuffer(GL_FRAMEBUFFER, scaleFramebuffer)
                        glBindTexture(GL_TEXTURE_2D, scaleColor)
                        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
                        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, scaleColor, 0)
                        glBindRenderbuffer(GL_RENDERBUFFER, scaleDepth)
                        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT32F, SIZE, SIZE)
                        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, scaleDepth)
                        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "Scale float-depth FBO is incomplete" }
                        scaleDepthBits = glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE)
                        scaleDepthType = glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE)
                        require(scaleDepthBits == 32 && scaleDepthType == GL_FLOAT)
                        if (scaleViewport != null) {
                            scaleViewportFramebuffer = glGenFramebuffers(); scaleViewportColor = glGenTextures(); scaleViewportDepth = glGenRenderbuffers()
                            glBindFramebuffer(GL_FRAMEBUFFER, scaleViewportFramebuffer)
                            glBindTexture(GL_TEXTURE_2D, scaleViewportColor)
                            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, scaleViewport.width, scaleViewport.height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
                            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, scaleViewportColor, 0)
                            glBindRenderbuffer(GL_RENDERBUFFER, scaleViewportDepth)
                            glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT32F, scaleViewport.width, scaleViewport.height)
                            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, scaleViewportDepth)
                            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "Scale full-viewport FBO is incomplete" }
                            require(glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE) == 32 &&
                                glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE) == GL_FLOAT)
                        }
                        glBindFramebuffer(GL_FRAMEBUFFER, isolationFramebuffer)
                        glBindTexture(GL_TEXTURE_2D, previousTexture); glBindRenderbuffer(GL_RENDERBUFFER, previousRenderbuffer)
                    }
                    val isolationDepthSamples = linkedMapOf<String, Float>()
                    fun sampleIsolationDepth(label: String) { isolationDepthSamples[label] = GeckoRasterStateProbe.depth((fullViewport?.cropX ?: 0) + 121, (fullViewport?.cropY ?: 0) + SIZE - 1 - 55) }
                    var isolationRasterState: com.fasterxml.jackson.databind.node.ObjectNode? = null
                    val collapsedGeometry = renderEvidence.collapsedGeometry
                    val projectedAreas = renderEvidence.projectedAreas
                    val smallProjectedFrames = renderEvidence.smallProjectedFrames
                    val emptyCollapsedFrames = renderEvidence.emptyCollapsedFrames
                    val instances = renderEvidence.instances
                    val facingControls = renderEvidence.facingControls
                    val localPoints = renderEvidence.localPoints
                    val localUvs = renderEvidence.localUvs
                    val localOffsets = renderEvidence.localOffsets
                    val faceAssignments = renderEvidence.faceAssignments
                    val faceAmbiguities = renderEvidence.faceAmbiguities
                    val faceDifferences = renderEvidence.faceDifferences
                    var reorderedReferenceVsNative: Int? = null
                    var reorderedReferenceVsUpstream: Int? = null
                    val flippedFaceDifferences = renderEvidence.flippedFaceDifferences
                    val sampleProbes = renderEvidence.sampleProbes
                    val faceDepthProbes = renderEvidence.faceDepthProbes
                    val vertexProbes = renderEvidence.vertexProbes
                    val guiVertexProbes = renderEvidence.guiVertexProbes
                    val uvErrors = renderEvidence.uvErrors
                    val previewVertexErrors = renderEvidence.previewVertexErrors
                    val matchedQuads = renderEvidence.matchedQuads
                    val diagonalDifferences = renderEvidence.diagonalDifferences
                    val transformNames = renderEvidence.transformNames
                    val normalProbeSamples = renderEvidence.normalProbeSamples
                    val scaleLightSamples = renderEvidence.scaleLightSamples
                    val renderSettings = GeckoCandidateCaptureRenderSettings(
                        views = views,
                        diagnosticReference = diagnosticReference,
                        rawVertices = rawVertices,
                        reference = reference,
                        scaleGeometryOnly = scaleGeometryOnly,
                        previewReferenceCheck = previewReferenceCheck,
                        experimentalGameDepth = experimentalGameDepth,
                        experimentalGuiScale = experimentalGuiScale,
                        experimentalGuiModelScale = experimentalGuiModelScale,
                        experimentalGuiUlpBias = experimentalGuiUlpBias,
                        fullViewport = fullViewport,
                        waveUvProbe = waveUvProbe,
                        probeView = probeView,
                        partialScaleReference = partialScaleReference,
                        scaleDepthExperiment = scaleDepthExperiment,
                        genericLocalExperiment = genericLocalExperiment,
                        scaleViewport = scaleViewport,
                        quadStageBytes = quadStageBytes,
                        scalePackedNormals = scalePackedNormals,
                        excludedScaleFrames = excludedScaleFrames,
                        isolationFramebuffer = isolationFramebuffer,
                        scaleFramebuffer = scaleFramebuffer,
                        scaleViewportFramebuffer = scaleViewportFramebuffer,
                    )
                    val renderEnvironment = GeckoCandidateCaptureRenderEnvironment(
                        context = context,
                        system = system,
                        binding = binding,
                        model = model,
                        texture = texture,
                        native = native,
                        buffer = buffer,
                        featureModel = featureModel,
                        featureRenderer = featureRenderer,
                        layerControlResource = layerControlResource,
                        layerControlTexture = layerControlTexture,
                        layerControlModel = layerControlModel,
                        mirrorModel = mirrorModel,
                        fireflyGlowBytes = fireflyGlowBytes,
                        glowMaskBytes = glowMaskBytes,
                        fireflyGlowTexture = fireflyGlowTexture,
                        fireflyGlowModel = fireflyGlowModel,
                        glowModels = glowModels,
                        glowTextures = glowTextures,
                        units = units,
                        fallback = fallback,
                        minecraftEyes = minecraftEyes,
                        normalProbe = normalProbe,
                        packedLightProbe = packedLightProbe,
                    )
                    fun readFrame(cropX: Int = fullViewport?.cropX ?: 0, cropY: Int = fullViewport?.cropY ?: 0): BufferedImage {
                        glFinish()
                        val pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4)
                        glReadPixels(cropX, cropY, SIZE, SIZE, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
                        val frame = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB)
                        for (y in 0 until SIZE) for (x in 0 until SIZE) {
                            val p = (y * SIZE + x) * 4
                            frame.setRGB(x, SIZE - 1 - y, (pixels.get(p + 3).toInt() and 255 shl 24) or (pixels.get(p).toInt() and 255 shl 16) or (pixels.get(p + 1).toInt() and 255 shl 8) or (pixels.get(p + 2).toInt() and 255))
                        }
                        return frame
                    }
                    val renderCallbacks = GeckoCandidateCaptureRenderCallbacks(
                        sampleIsolationDepth = ::sampleIsolationDepth,
                        flippedDiagonal = ::flippedDiagonal,
                        source = ::source,
                        bounded = ::bounded,
                        readFrame = { x, y -> readFrame(x, y) },
                    )
                    GeckoCandidateCaptureRenderSession(renderEnvironment, renderSettings, renderEvidence, renderCallbacks).renderViews()
                    val ladderCameraBytes = renderEvidence.ladderCameraBytes
                    val scale = renderEvidence.scale
                    val gpuUniformReadbacks = renderEvidence.gpuUniformReadbacks
                    val rangedDrawVerified = renderEvidence.rangedDrawVerified
                    val productionStreamDrawVerified = renderEvidence.productionStreamDrawVerified
                    val productionStreamPackedNormals = renderEvidence.productionStreamPackedNormals
                    fireflyEntityStream = renderEvidence.fireflyEntityStream
                    isolationRasterState = renderEvidence.isolationRasterState
                    reorderedReferenceVsNative = renderEvidence.reorderedReferenceVsNative
                    reorderedReferenceVsUpstream = renderEvidence.reorderedReferenceVsUpstream
                    val triggerApiStates = linkedMapOf<String, Triple<Double, Boolean, String?>>()
                    if (System.getProperty("gecko.triggerApiControl") == "true") {
                        require(System.getProperty("gecko.unshadedControl") == "true" && ladderCameraBytes == null && !experimentalGameDepth)
                        val wave = "animation.fixture.wave"
                        val trigger = "animation.fixture.trigger"
                        require(wave in model.neutralAnimations && trigger in model.neutralAnimations)
                        val animation = GeckoLibRawAnimation.begin().thenLoop(wave)
                        val event = ResourceLocation("acceptance", "trigger_test")
                        val identity = requireNotNull(model.contentIdentity)
                        GeckoLibControllerBindingRegistry.register("trigger-api-acceptance", identity) {
                            listOf(GeckoLibControllerDefinition(
                                name = "acceptance", transitionSeconds = 0f,
                                triggerableAnimations = mapOf("acceptance_trigger" to trigger),
                                eventTriggers = mapOf(event to "acceptance_trigger"),
                                predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.PlayRaw(animation) },
                            ))
                        }.use {
                            val instance = SkeletalInstance(context, model, model.transform.instance())
                            val manager = instance.geckoAnimation
                            require(manager.active)
                            val controller = requireNotNull(manager.controllers)
                            var previous = 0.0
                            for ((name, tick) in listOf("warmup" to 0.0, "warmup2" to 1.0, "wave" to 11.0, "start" to 12.0,
                                "running" to 17.0, "quarter" to 22.0, "three-quarter" to 32.0, "finish" to 37.0,
                                "after" to 38.0, "resume" to 39.0)) {
                                if (name == "start") require(manager.triggerEvent(event) == 1)
                                val delta = if (name == "warmup2") 0.0 else (tick - previous) / 20.0
                                instance.transform.reset()
                                manager.draw(delta.seconds, GeckoLibAnimationState((tick / 20.0).toFloat()))
                                previous = tick
                                if (name.startsWith("warmup")) continue
                                instance.update(Vec3f(0f, 0f, 0f))
                                instance.transform.transform(instance.matrix.unsafe)
                                instance.transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                                native.setInt("uSkeletalUnshaded", 1)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                model.mesh.draw()
                                frames["trigger-api-$name.png"] = readFrame()
                                triggerApiStates[name] = Triple(tick, controller.isPlayingTriggeredAnimation("acceptance"), controller.current("acceptance"))
                            }
                        }
                        native.setInt("uSkeletalUnshaded", 0)
                    }
                    if (System.getProperty("gecko.triggerApiControl") == "true") {
                        val identity = requireNotNull(model.contentIdentity)
                        var eyesVisible = true
                        val definition = GeckoLibRenderLayerDefinition("diagnostic-eyes", layerControlResource,
                            blend = GeckoLibRenderLayerBlend.EYES, fullBright = true,
                            predicate = GeckoLibRenderLayerPredicate { eyesVisible })
                        GeckoLibRenderLayerRegistry.register("eyes-route-acceptance", identity, listOf(definition)).use { registration ->
                            // The registry snapshot is internal to the main Kotlin module.
                            val snapshotMethod = GeckoLibRenderLayerRegistry::class.java.methods.single { it.name.startsWith("snapshot$") }
                            val snapshot = requireNotNull(snapshotMethod.invoke(GeckoLibRenderLayerRegistry, identity))
                            val registrationId = snapshot.javaClass.getMethod("getRegistrationId").invoke(snapshot) as Long
                            val base = binding.model.bake(mapOf(binding.defaultMaterial to texture), SkeletalMesh(context), buildPreview = false)
                            val eyes = binding.model.bake(mapOf(binding.defaultMaterial to requireNotNull(layerControlTexture)), SkeletalMesh(context), buildPreview = false)
                            val routed = base.copy(renderLayers = mapOf("diagnostic-eyes" to
                                BakedSkeletalRenderLayer(registrationId, SkeletalRenderLayerBlend.EYES, true, eyes.mesh)))
                            routed.load()
                            try {
                                val entities = EntityRendererTestUtil.create()
                                context::camera.forceSet(entities.context.camera)
                                context::thread.forceSet(Thread.currentThread())
                                val textureManager = system.createTextureManager()
                                textureManager::static.forceSet(textureArray)
                                context::textures.forceSet(textureManager)
                                val manager = SkeletalManager::class.java.allocate()
                                manager::buffer.forceSet(buffer)
                                manager::shader.forceSet(SkeletalShader(native, buffer))
                                context::skeletal.forceSet(manager)
                                val proxy = with(EntityRendererTestUtil) { entities.createEntity(Pig) }
                                entities::context.forceSet(context)
                                val renderer = object : EntityRenderer<Pig>(entities, proxy) {}
                                val subject = routed.createInstance(context)
                                subject.load()
                                try {
                                    val feature = SkeletalFeature(renderer, subject)
                                    subject.transform.reset(); subject.update(Vec3f(0f, 0f, 0f))
                                    subject.transform.transform(subject.matrix.unsafe)
                                    subject.transform.pack(buffer.data); buffer.upload(0, routed.transformCount * 16 - 1)
                                    fun seedDepth() {
                                        system.reset(faceCulling = false)
                                        // Use the wrapper so its cached values stay synchronized with GL.
                                        manager.shader.use()
                                        native.setVec4f("uTintColor", Vec4f(1f))
                                        manager.shader.unshaded = true
                                        manager.shader.alphaCutoff = 0.1f
                                        manager.shader.preserveZeroAlpha = false
                                        glClearColor(0.2f, 0.2f, 0.2f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                        glColorMask(false, false, false, false); routed.mesh.draw(); glColorMask(true, true, true, true)
                                    }
                                    seedDepth()
                                    feature.drawLayer(EntityLayer.Translucent)
                                    frames["live-layer-eyes-feature.png"] = readFrame()
                                    eyesVisible = false
                                    seedDepth(); feature.drawLayer(EntityLayer.Translucent)
                                    frames["live-layer-eyes-disabled.png"] = readFrame()
                                    eyesVisible = true
                                    seedDepth(); feature.drawLayer(EntityLayer.Translucent)
                                    frames["live-layer-eyes-reenabled.png"] = readFrame()
                                    registration.close()
                                    seedDepth(); feature.drawLayer(EntityLayer.Translucent)
                                    frames["live-layer-eyes-closed.png"] = readFrame()
                                    system.reset(faceCulling = false)
                                    native.setInt("uSkeletalUnshaded", 1); native.setFloat("uAlphaCutoff", 0.1f); native.setInt("uPreserveZeroAlpha", 0)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    glColorMask(false, false, false, false); routed.mesh.draw(); glColorMask(true, true, true, true)
                                    system.reset(blending = true, faceCulling = true, depthMask = false,
                                        sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE, destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE, destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE, depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                    native.setVec4f("uTintColor", Vec4f(1f)); native.setInt("uSkeletalUnshaded", 1)
                                    native.setFloat("uAlphaCutoff", 0f); native.setInt("uPreserveZeroAlpha", 1)
                                    eyes.mesh.draw()
                                    frames["live-layer-eyes-manual.png"] = readFrame()
                                } finally { glColorMask(true, true, true, true); glClearColor(0.12f, 0.15f, 0.2f, 1f); subject.unload() }
                            } finally { routed.unload() }
                        }
                    }
                    check(glGetError() == GL_NO_ERROR) { "OpenGL capture failed" }
                    Files.createDirectory(output)
                    frames.forEach { (name, frame) -> check(ImageIO.write(frame, "png", output.resolve(name).toFile())) }
                    if (referenceBytes != null) Files.write(output.resolve("reference-vertices.json"), referenceBytes)
                    if (quadStageBytes != null) Files.write(output.resolve("reference-quad-inputs.json"), quadStageBytes)
                    if (mirrorControl != null) Files.write(output.resolve("mirror-control.geo.json"), mirrorControl.geometry)
                    val metadata = Jackson.MAPPER.createObjectNode().apply {
                        put("schema", 1); put("candidateManifestSha256", manifestHash)
                        require(gpuUniformReadbacks == views.size)
                        putObject("gpuUniformReadback").apply {
                            put("frames", gpuUniformReadbacks); put("floatsPerFrame", model.transformCount * 16)
                            put("bitExact", true); put("scope", "isolated OpenGL candidate buffer readback before drawing; not live GPU capture")
                        }
                        if (partialScaleReference && !scaleGeometryOnly) { val excluded = putArray("experimentalPartialReferenceExcluded"); excludedScaleFrames.sorted().forEach(excluded::add) }
                        if (scaleGeometryOnly) {
                            val previewErrors = putObject("scalePreviewVertexErrors")
                            previewVertexErrors.forEach { (name, error) -> previewErrors.put(name, error) }
                            val retained = putArray("geckoFaceNormalSources")
                            model.geckoFaceNormalSources.forEach { face -> retained.addObject().apply {
                                put("firstVertex", face.firstVertex); put("transform", face.transform); put("path", face.path); put("normalMask", face.normalMask)
                                val rotation = putArray("cubeRotationRadians"); listOf(face.source.nativeCubeRotation.x, face.source.nativeCubeRotation.y, face.source.nativeCubeRotation.z).forEach(rotation::add)
                                val normal = putArray("referenceFaceNormal"); listOf(face.source.referenceFaceNormal.x, face.source.referenceFaceNormal.y, face.source.referenceFaceNormal.z).forEach(normal::add)
                            } }
                            require(rangedDrawVerified && productionStreamDrawVerified) { "GPU stream or ranged draw control was not run" }
                            put("gpuProductionStreamDrawVerified", true)
                            put("gpuProductionStreamBatchFaces", 1025)
                            putObject("gpuProductionStreamDraw").apply {
                                put("view", "clip-1-sample-3.png")
                                val normals = putArray("packedNormals")
                                productionStreamPackedNormals.forEach { normal -> val row = normals.addArray(); normal.forEach(row::add) }
                            }
                            put("gpuRangedDrawVerified", true)
                            put("experimentalScaleGeometryOnly", true)
                            val replaced = putArray("experimentalScaleGeometryReplacedNormals")
                            excludedScaleFrames.sorted().forEach(replaced::add)
                            if (!scaleDepthExperiment) putObject("scaleDepthControl").apply {
                                put("baselineFunction", isolationDepthFunction)
                                put("framebufferDepthBits", isolationDepthBits)
                                put("framebufferDepthComponentType", isolationDepthType)
                                put("floatDepthBits", scaleDepthBits); put("floatDepthComponentType", scaleDepthType)
                                put("scope", "Test-only native LESS and LEQUAL controls in baseline and float-depth buffers; not a production state change")
                            }
                            if (!scaleDepthExperiment && scaleViewport != null) putObject("scaleViewportControl").apply {
                                put("width", scaleViewport.width); put("height", scaleViewport.height); put("cropSize", SIZE)
                                put("depthBits", 32); put("depthComponentType", GL_FLOAT); put("depthFunction", GL_LEQUAL)
                                put("scope", "Test-only centered crop from full-size float-depth framebuffer; not production parity")
                            }
                            if (scaleDepthExperiment) putObject("experimentalScaleDepthExperiment").apply {
                                put("framebufferDepthBits", isolationDepthBits)
                                put("framebufferDepthComponentType", isolationDepthType)
                                put("depthFunction", isolationDepthFunction)
                                put("scope", "Reconstructed GUI depth in full-size float-depth framebuffer; not production parity")
                            }
                        }
                        fullViewport?.writeMetadata(this)
                        if (waveUvProbe) put("experimentalWaveUvProbe", true)
                        if (experimentalGameDepth) {
                            putObject("experimentalGameDepth").apply {
                                put("guiScale", experimentalGuiScale); put("guiModelScale", experimentalGuiModelScale ?: (128f * scale / experimentalGuiScale)); put("guiUlpBias", experimentalGuiUlpBias)
                                put("scope", "Test-only GL_DEPTH_COMPONENT32F framebuffer and split GUI Z calculation; not the production shader")
                                val probes = putArray("vertexProbes")
                                guiVertexProbes.forEach { sample ->
                                    probes.addObject().apply {
                                        put("referenceQuad", sample.referenceQuad); put("referenceVertex", sample.referenceVertex)
                                        putArray("worldZGuiZClipZW").apply { sample.values.forEach { add(it) } }
                                        putArray("nativeClip").apply { sample.nativeClip.forEach { add(it) } }
                                    }
                                }
                                val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
                                val probeSource = repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoVertexPrecisionProbe.kt")
                                put("vertexProbeSourceSha256", hash(Files.readAllBytes(probeSource)))
                            }
                        }
                        if (System.getProperty("gecko.quadIsolation") == "true") {
                            put("quadIsolationDepthFunction", isolationDepthFunction)
                            put("quadIsolationFramebuffer", isolationFramebuffer)
                            put("quadIsolationDepthBits", isolationDepthBits)
                            put("quadIsolationDepthComponentType", isolationDepthType)
                            set<com.fasterxml.jackson.databind.node.ObjectNode>("quadIsolationRasterState", requireNotNull(isolationRasterState))
                            put("rasterProbeSourceSha256", hash(Files.readAllBytes(Path.of(requireNotNull(System.getProperty("gecko.repository"))).resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoRasterStateProbe.kt"))))
                            val depths = putObject("quadIsolationDepthSamples")
                            isolationDepthSamples.forEach { (name, value) ->
                                require(value.isFinite())
                                depths.putObject(name).apply { put("value", value); put("floatBits", value.toRawBits()) }
                            }
                        }
                        if (System.getProperty("gecko.unshadedControl") == "true" || scaleDepthExperiment) {
                            val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
                            val source = repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateRenderTest.kt")
                            put("captureSourceSha256", hash(Files.readAllBytes(source)))
                            put("captureImplementationSha256", captureImplementationHash(repository))
                        }
                        put("scope", "Isolated Minosoft native skeletal shader, one static texture, neutral views and sampled local animation poses")
                        put("renderer", glGetString(GL_RENDERER)); put("openGlVersion", glGetString(GL_VERSION))
                        val inputs = putObject("inputs"); inputHashes.forEach { (name, digest) -> inputs.put(name, digest) }
                        if (ladderCameraBytes != null) put("experimentalLadderCamera", hash(ladderCameraBytes))
                        put("camera", if (ladderCameraBytes == null) "Orthographic, looking toward negative Z, fixed across all views and centered on the union of sampled mesh bounds; longest extent occupies 85% of frame" else "Diagnostic camera borrowed from a separate fixture manifest")
                        val frameBounds = putObject("bounds"); bounds.forEach { (name, values) -> val array = frameBounds.putArray(name); values.forEach(array::add) }
                        val images = putObject("images"); frames.keys.forEach { name -> images.put(name, hash(Files.readAllBytes(output.resolve(name)))) }
                        if (triggerApiStates.isNotEmpty()) {
                            put("triggerApiControl", "Minosoft retained GeckoLibAnimationManager with host event and injected tick deltas, unshaded native shader")
                            put("liveTintControl", "Opaque green two-pass control, LEQUAL, unshaded native shader")
                            put("liveTranslucentControl", "Green alpha 128/255, SRC_ALPHA ONE_MINUS_SRC_ALPHA, LEQUAL, depth writes off, unshaded native shader")
                            put("liveLayerOrderControl", "Green and red alpha 128/255 in both orders, LEQUAL, depth writes off, unshaded native shader")
                            put("liveTextureControl", hash(requireNotNull(layerControlBytes)))
                            put("liveEyesControl", "Registered SkeletalFeature EYES layer, full bright, depth-only base, additive ONE ONE, LEQUAL")
                            val states = putObject("triggerApiStates")
                            triggerApiStates.forEach { (name, state) -> states.putObject(name).apply {
                                put("tick", state.first); put("triggered", state.second)
                                if (state.third == null) putNull("clip") else put("clip", state.third)
                            } }
                        }
                        if (mirrorControl != null) {
                            val control = putObject("mirrorControl")
                            control.put("geometrySha256", hash(mirrorControl.geometry))
                            val paths = control.putArray("changedPaths"); mirrorControl.changedPaths.forEach(paths::add)
                            val differences = control.putObject("differentPixels")
                            views.forEach { view ->
                                val nativeFrame = frames.getValue(view.file); val altered = frames.getValue("mirror-control-${view.file}")
                                differences.put(view.file, (0 until SIZE * SIZE).count { nativeFrame.getRGB(it % SIZE, it / SIZE) != altered.getRGB(it % SIZE, it / SIZE) })
                            }
                        }
                        val allNormals = putArray("normalPrecisionSamples")
                        normalProbeSamples.forEach { sample ->
                            allNormals.addObject().apply {
                                put("view", sample.view); put("quad", sample.quad); put("referenceQuad", sample.referenceQuad); put("transform", sample.transform)
                                val local = putArray("localNormalAndShade"); sample.local.forEach(local::add)
                                val upstream = putArray("upstreamNormalAndShade"); sample.upstream.forEach(upstream::add)
                                val input = putArray("inputNormal"); sample.inputNormal.forEach(input::add)
                                val transform = putArray("inputTransform"); sample.inputTransform.forEach(transform::add)
                                val reference = putArray("inputUpstreamNormal"); sample.inputUpstream.forEach(reference::add)
                                put("flatMask", sample.mask)
                            }
                        }
                        if (scaleGeometryOnly) {
                            put("scaleLightIncludeSha256", "de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d")
                            put("scaleLightScope", "Controlled light directions in standalone capture coordinates; not a live world draw")
                            val samples = putArray("scaleLightSamples")
                            scaleLightSamples.forEach { sample -> samples.addObject().apply {
                                put("view", sample.view); put("nativeQuad", sample.nativeQuad); put("referenceQuad", sample.referenceQuad)
                                val packed = putArray("gamePackedNormal"); sample.packed.forEach(packed::add)
                                val history = putArray("nativeHistoryPackedNormal"); sample.historyPacked.forEach(history::add)
                                put("gameShade", sample.gameShade); put("nativeShade", sample.nativeShade)
                            } }
                        }
                        if (referenceBytes != null) {
                            put("referenceVerticesSha256", hash(referenceBytes))
                            if (previewReferenceCheck) {
                                val preview = putObject("previewVertexErrors")
                                previewVertexErrors.forEach { (name, error) -> preview.put(name, error) }
                            }
                            if (genericLocalExperiment) GeckoCandidateCaptureDiagnostics.recordLocalGeometryComparisons(this, frames, views.map { it.file })
                            if (scaleDepthExperiment) {
                                put("nativeLocalOrderScope", "Native face order, diagonals, UVs, local vertices, and evaluated matrices; experimental GUI depth and reference CPU-transformed replay")
                                GeckoCandidateCaptureDiagnostics.recordMagnifiedScaleControls(this, frames)
                                val localOrder = putObject("nativeLocalOrderDifferentPixels")
                                views.forEach { view ->
                                    val actual = frames.getValue("native-local-order-${view.file}"); val reference = frames.getValue("upstream-${view.file}")
                                    localOrder.put(view.file, (0 until SIZE * SIZE).count { actual.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                }
                            }
                            val differences = putObject("differentPixels")
                            views.forEach { view ->
                                val local = frames.getValue(view.file); val upstream = frames.getValue("upstream-${view.file}")
                                differences.put(view.file, (0 until SIZE * SIZE).count { local.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) })
                            }
                            if (facingControls.isNotEmpty()) {
                                val controls = putObject("facingControlDifferentPixels")
                                views.forEach { view ->
                                    val control = frames.getValue("facing-control-${view.file}"); val upstream = frames.getValue("upstream-${view.file}")
                                    controls.put(view.file, (0 until SIZE * SIZE).count { control.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) })
                                }
                            }
                            if (glowReference != null) {
                                put("glowReferenceManifestSha256", glowReference)
                                val glowDifferences = putObject("glowDifferentPixels")
                                val glowVisible = putObject("glowVisiblePixels")
                                views.forEach { view ->
                                    val local = frames.getValue("glow-native-${view.file}"); val upstream = frames.getValue("glow-upstream-${view.file}")
                                    glowDifferences.put(view.file, (0 until SIZE * SIZE).count { local.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) })
                                    val baseOnly = frames.getValue("glow-base-only-${view.file}")
                                    glowVisible.put(view.file, (0 until SIZE * SIZE).count { local.getRGB(it % SIZE, it / SIZE) != baseOnly.getRGB(it % SIZE, it / SIZE) })
                                }
                            }
                            if (fireflyGlowModel != null) {
                                put("fireflyFeatureRoute", "naturalist-adapter-proxy-loader-bake")
                                put("fireflyMinecraftEyesJarSha256", "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21")
                                val visible = putObject("fireflyLayerDifferentPixels")
                                val submitted = putObject("fireflyFeatureDifferentPixels")
                                val minecraftComparison = putObject("fireflyMinecraftEyesDifferentPixels")
                                val minecraftNativeComparison = putObject("fireflyMinecraftVsUpstreamNativeEyesPixels")
                                val minecraftReversedComparison = putObject("fireflyMinecraftVsReversedEyesPixels")
                                val minecraftControls = putObject("fireflyMinecraftControls")
                                val unshadedDifferences = putObject("fireflyUnshadedBaseDifferentPixels")
                                val normalSamples = putArray("fireflyNormalSamples")
                                normalProbeSamples.filter { it.view in setOf("yaw-225.png", "yaw-315.png") }.forEach { sample ->
                                    normalSamples.addObject().apply {
                                        put("view", sample.view); put("quad", sample.quad); put("referenceQuad", sample.referenceQuad); put("transform", sample.transform)
                                        val local = putArray("localNormalAndShade"); sample.local.forEach(local::add)
                                        val upstream = putArray("upstreamNormalAndShade"); sample.upstream.forEach(upstream::add)
                                        val input = putArray("inputNormal"); sample.inputNormal.forEach(input::add)
                                        val transform = putArray("inputTransform"); sample.inputTransform.forEach(transform::add)
                                        val reference = putArray("inputUpstreamNormal"); sample.inputUpstream.forEach(reference::add)
                                        put("flatMask", sample.mask)
                                    }
                                }
                                views.forEach { view ->
                                    val lit = frames.getValue("firefly-lit-${view.file}")
                                    val unlit = frames.getValue("firefly-unlit-${view.file}")
                                    visible.put(view.file, (0 until SIZE * SIZE).count { lit.getRGB(it % SIZE, it / SIZE) != unlit.getRGB(it % SIZE, it / SIZE) })
                                    val featureLit = frames.getValue("firefly-feature-lit-${view.file}")
                                    val featureUnlit = frames.getValue("firefly-feature-unlit-${view.file}")
                                    val minecraft = frames.getValue("firefly-minecraft-eyes-${view.file}")
                                    val referenceNative = frames.getValue("firefly-upstream-native-eyes-${view.file}")
                                    val reversed = frames.getValue("firefly-reversed-eyes-${view.file}")
                                    val noCull = frames.getValue("firefly-minecraft-no-cull-${view.file}")
                                    val noDepth = frames.getValue("firefly-minecraft-no-depth-${view.file}")
                                    val sameShaderBase = frames.getValue("firefly-same-shader-base-${view.file}")
                                    val sameShaderEyes = frames.getValue("firefly-same-shader-eyes-${view.file}")
                                    val referenceBase = frames.getValue("upstream-${view.file}")
                                    val unshadedLocal = frames.getValue("firefly-unshaded-local-${view.file}")
                                    val unshadedUpstream = frames.getValue("firefly-unshaded-upstream-${view.file}")
                                    unshadedDifferences.put(view.file, (0 until SIZE * SIZE).count { unshadedLocal.getRGB(it % SIZE, it / SIZE) != unshadedUpstream.getRGB(it % SIZE, it / SIZE) })
                                    minecraftComparison.put(view.file, (0 until SIZE * SIZE).count { minecraft.getRGB(it % SIZE, it / SIZE) != featureLit.getRGB(it % SIZE, it / SIZE) })
                                    minecraftNativeComparison.put(view.file, (0 until SIZE * SIZE).count { minecraft.getRGB(it % SIZE, it / SIZE) != referenceNative.getRGB(it % SIZE, it / SIZE) })
                                    minecraftReversedComparison.put(view.file, (0 until SIZE * SIZE).count { minecraft.getRGB(it % SIZE, it / SIZE) != reversed.getRGB(it % SIZE, it / SIZE) })
                                    minecraftControls.putObject(view.file)
                                        .put("noCullVsBase", (0 until SIZE * SIZE).count { noCull.getRGB(it % SIZE, it / SIZE) != referenceBase.getRGB(it % SIZE, it / SIZE) })
                                        .put("noDepthVsBase", (0 until SIZE * SIZE).count { noDepth.getRGB(it % SIZE, it / SIZE) != referenceBase.getRGB(it % SIZE, it / SIZE) })
                                        .put("sameShaderEyesVsBase", (0 until SIZE * SIZE).count { sameShaderEyes.getRGB(it % SIZE, it / SIZE) != sameShaderBase.getRGB(it % SIZE, it / SIZE) })
                                    submitted.putObject(view.file)
                                        .put("lit", (0 until SIZE * SIZE).count { lit.getRGB(it % SIZE, it / SIZE) != featureLit.getRGB(it % SIZE, it / SIZE) })
                                        .put("unlit", (0 until SIZE * SIZE).count { unlit.getRGB(it % SIZE, it / SIZE) != featureUnlit.getRGB(it % SIZE, it / SIZE) })
                                }
                            }
                            if (localPoints.isNotEmpty()) {
                                if (scaleGeometryOnly) {
                                    val orders = putObject("scaleFaceOrders")
                                    views.forEach { view ->
                                        val order = orders.putArray(view.file)
                                        faceAssignments.getValue(view.file).forEach(order::add)
                                    }
                                    val ambiguities = putObject("scaleFaceCorrespondenceAmbiguity")
                                    views.forEach { view -> ambiguities.put(view.file, faceAmbiguities.getValue(view.file)) }
                                }
                                val diagnostics = putObject("cpuLocalDiagnostics")
                                views.forEach { view ->
                                    val cpu = frames.getValue("cpu-local-${view.file}")
                                    val local = frames.getValue(view.file); val upstream = frames.getValue("upstream-${view.file}")
                                    diagnostics.putObject(view.file)
                                        .put("nativePixels", (0 until SIZE * SIZE).count { cpu.getRGB(it % SIZE, it / SIZE) != local.getRGB(it % SIZE, it / SIZE) })
                                        .put("upstreamPixels", (0 until SIZE * SIZE).count { cpu.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) })
                                        .put("maximumMatchedUvDifference", uvErrors.getValue(view.file))
                                        .put("matchedQuadCount", matchedQuads.getValue(view.file))
                                        .put("oppositeDiagonalQuadCount", diagonalDifferences.getValue(view.file))
                                }
                            }
                            if (localPoints.isNotEmpty()) {
                                put("isolatedProbeView", probeView)
                                if (scaleDepthExperiment) {
                                    val hybrid = putArray("hybridReferenceFaces")
                                    val reference = frames.getValue("upstream-$probeView")
                                    val baseline = frames.getValue("cpu-local-$probeView")
                                    for (index in 0 until 12) {
                                        val image = frames.getValue("hybrid-reference-face-$index.png")
                                        hybrid.addObject().put("referenceQuad", index)
                                            .put("referencePixels", (0 until SIZE * SIZE).count { image.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                            .put("cpuLocalPixels", (0 until SIZE * SIZE).count { image.getRGB(it % SIZE, it / SIZE) != baseline.getRGB(it % SIZE, it / SIZE) })
                                    }
                                    val combined = frames.getValue("hybrid-reference-faces-6-8.png")
                                    putObject("hybridCombinedFaces").apply {
                                        putArray("referenceQuads").apply { add(6); add(8) }
                                        put("referencePixels", (0 until SIZE * SIZE).count { combined.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                        put("cpuLocalPixels", (0 until SIZE * SIZE).count { combined.getRGB(it % SIZE, it / SIZE) != baseline.getRGB(it % SIZE, it / SIZE) })
                                    }
                                    if (quadStageBytes != null) {
                                        val matrixFrame = frames.getValue("reference-quad-matrix.png")
                                        frames["native-tree-cube-matrices.png"]?.let { treeFrame ->
                                            putObject("nativeTreeCubeControl").apply {
                                                put("inputSha256", hash(quadStageBytes)); put("image", "native-tree-cube-matrices.png")
                                                put("referenceMatrixPixels", (0 until SIZE * SIZE).count { treeFrame.getRGB(it % SIZE, it / SIZE) != matrixFrame.getRGB(it % SIZE, it / SIZE) })
                                                put("referencePixels", (0 until SIZE * SIZE).count { treeFrame.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                            }
                                        }
                                        frames["native-local-tree-cube-matrices.png"]?.let { nativeLocal ->
                                            putObject("nativeLocalTreeCubeControl").apply {
                                                put("inputSha256", hash(quadStageBytes)); put("image", "native-local-tree-cube-matrices.png")
                                                put("referenceMatrixPixels", (0 until SIZE * SIZE).count { nativeLocal.getRGB(it % SIZE, it / SIZE) != matrixFrame.getRGB(it % SIZE, it / SIZE) })
                                                put("referencePixels", (0 until SIZE * SIZE).count { nativeLocal.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                            }
                                        }
                                        putObject("referenceQuadMatrixControl").apply {
                                            put("inputSha256", hash(quadStageBytes)); put("image", "reference-quad-matrix.png")
                                            put("referencePixels", (0 until SIZE * SIZE).count { matrixFrame.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                            put("cpuLocalPixels", (0 until SIZE * SIZE).count { matrixFrame.getRGB(it % SIZE, it / SIZE) != baseline.getRGB(it % SIZE, it / SIZE) })
                                        }
                                        frames["native-sequential-bone.png"]?.let { sequential ->
                                            putObject("nativeSequentialBoneControl").apply {
                                                put("inputSha256", hash(quadStageBytes)); put("image", "native-sequential-bone.png")
                                                put("referencePixels", (0 until SIZE * SIZE).count { sequential.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                                put("nativePixels", (0 until SIZE * SIZE).count { sequential.getRGB(it % SIZE, it / SIZE) != frames.getValue(probeView).getRGB(it % SIZE, it / SIZE) })
                                            }
                                        }
                                        frames["native-generated-cube-matrices.png"]?.let { generated ->
                                            putObject("nativeCombinedCubeControl").apply {
                                                put("inputSha256", hash(quadStageBytes)); put("image", "native-generated-cube-matrices.png")
                                                put("referencePixels", (0 until SIZE * SIZE).count { generated.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                                put("nativePixels", (0 until SIZE * SIZE).count { generated.getRGB(it % SIZE, it / SIZE) != frames.getValue(probeView).getRGB(it % SIZE, it / SIZE) })
                                            }
                                            val controls = putArray("nativeCubeTranslationControls")
                                            for (label in listOf("x", "y", "z", "xyz")) {
                                                val image = frames.getValue("native-cube-translation-$label.png")
                                                controls.addObject().put("axes", label).put("image", "native-cube-translation-$label.png")
                                                    .put("referencePixels", (0 until SIZE * SIZE).count { image.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                                    .put("nativePixels", (0 until SIZE * SIZE).count { image.getRGB(it % SIZE, it / SIZE) != generated.getRGB(it % SIZE, it / SIZE) })
                                            }
                                            frames["native-reassociated-cube-matrices.png"]?.let { reassociated ->
                                                putObject("nativeReassociatedCubeControl").apply {
                                                    put("inputSha256", hash(quadStageBytes)); put("image", "native-reassociated-cube-matrices.png")
                                                    put("referencePixels", (0 until SIZE * SIZE).count { reassociated.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
                                                    put("nativePixels", (0 until SIZE * SIZE).count { reassociated.getRGB(it % SIZE, it / SIZE) != generated.getRGB(it % SIZE, it / SIZE) })
                                                }
                                            }
                                        }
                                    }
                                }
                                put("referenceNativeOrderVsNativePixels", requireNotNull(reorderedReferenceVsNative))
                                put("referenceNativeOrderVsUpstreamPixels", requireNotNull(reorderedReferenceVsUpstream))
                                val quadOrder = putArray("nativeToReferenceQuadOrder")
                                faceAssignments.getValue(probeView).forEach(quadOrder::add)
                                val faces = putArray("isolatedQuadDifferences")
                                faceDifferences.forEach { (local, data) -> faces.addObject().put("nativeQuad", local).put("upstreamQuad", data.first).put("transformId", data.second).put("transformPath", transformNames.getValue(data.second)).put("differentPixels", data.third).put("alternateDiagonalDifferentPixels", flippedFaceDifferences.getValue(local)) }
                                val imageSize = requireNotNull(ImageIO.read(textureBytes.inputStream()))
                                put("probeTextureArrayWidth", kotlin.math.round(imageSize.width / texture.transformU(1f)).toInt())
                                put("probeTextureArrayHeight", kotlin.math.round(imageSize.height / texture.transformV(1f)).toInt())
                                putArray("probeTextureOrigin").apply { add(texture.transformU(0f)); add(texture.transformV(0f)) }
                                putArray("probeTextureEnd").apply { add(texture.transformU(1f)); add(texture.transformV(1f)) }
                                val probes = putArray("isolatedSampleProbes")
                                sampleProbes.forEach { sample -> probes.addObject().apply {
                                    put("nativeQuad", sample.quad); put("x", sample.x); put("y", sample.y)
                                    val nativeValues = putArray("native"); sample.native.forEach(nativeValues::add)
                                    val upstreamValues = putArray("upstream"); sample.upstream.forEach(upstreamValues::add)
                                } }
                                val vertices = putArray("isolatedVertexProbes")
                                vertexProbes.forEach { value -> vertices.addObject().apply {
                                    put("nativeQuad", value.quad); put("vertex", value.vertex); put("upstreamVertex", value.upstreamVertex)
                                    val cpu = putArray("cpuPosition"); listOf(value.cpu.x, value.cpu.y, value.cpu.z).forEach(cpu::add)
                                    val upstream = putArray("upstreamPosition"); value.upstream.forEach(upstream::add)
                                    val gpu = putArray("gpuWorldAndClip"); value.gpu.forEach(gpu::add)
                                    if (scaleDepthExperiment) {
                                        val input = putArray("localPosition"); value.input.forEach(input::add)
                                        val matrix = putArray("transformColumnMajor"); value.transform.forEach(matrix::add)
                                    }
                                } }
                                if (scaleDepthExperiment) {
                                    val depths = putArray("isolatedCompositeDepthProbes")
                                    faceDepthProbes.forEach { value -> depths.addObject().apply {
                                        put("nativeQuad", value.quad); put("x", value.x); put("y", value.y)
                                        put("nativeDepth", value.nativeDepth); put("referenceDepth", value.referenceDepth)
                                        put("nativeColor", value.nativeColor); put("referenceColor", value.referenceColor)
                                    } }
                                }
                            }
                        }
                        val collapsed = putArray("emptyCollapsedFrames"); emptyCollapsedFrames.sorted().forEach(collapsed::add)
                        val small = putArray("smallProjectedFrames"); smallProjectedFrames.sorted().forEach(small::add)
                        val scenarios = putArray("views")
                        views.forEach { view -> scenarios.addObject().apply {
                            put("image", view.file); put("label", view.label); put("yawDegrees", view.yaw)
                            put("emptyCollapsedGeometry", view.file in emptyCollapsedFrames)
                            put("smallProjectedGeometry", view.file in smallProjectedFrames)
                            if (view.clip != null) {
                                put("clip", view.clip)
                                if (view.authoredSeconds == null) {
                                    put("seconds", view.seconds)
                                } else {
                                    put("seconds", view.authoredSeconds)
                                    put("authoredKey", true)
                                }
                            }
                        } }
                        fireflyEntityStream?.let { result ->
                            val stream = putObject("naturalistEntityStream")
                            result.counts.forEach { (name, counts) -> stream.putObject(name).put("opaqueDraws", counts.opaque)
                                .put("totalDraws", counts.total).put("fallbacks", counts.fallbacks) }
                        }
                        val pending = putArray("notAssessed"); if (referenceBytes == null) pending.add("upstream renderer vertices")
                        if (partialScaleReference) pending.add(if (scaleGeometryOnly) "reference normals and lighting for all frames" else "extreme and non-finite reference normal frames")
                        listOf("upstream animation parity", "controller timing and events", "unsampled animation times", "multiple textures and materials", "shader packs", "Minecraft framebuffer parity", "artistic approval").forEach(pending::add)
                    }
                    GeckoCandidateCaptureReportWriter.write(GeckoCandidateCaptureReportInput(
                        output = output,
                        metadata = metadata,
                        views = views,
                        normalProbeSamples = normalProbeSamples,
                        emptyCollapsedFrames = emptyCollapsedFrames,
                        smallProjectedFrames = smallProjectedFrames,
                        reference = reference,
                        scaleGeometryOnly = scaleGeometryOnly,
                        excludedScaleFrames = excludedScaleFrames.toSet(),
                        genericLocalExperiment = genericLocalExperiment,
                        scaleDepthExperiment = scaleDepthExperiment,
                        localPoints = localPoints.keys,
                        facingControls = facingControls.keys,
                        mirrorControl = mirrorControl,
                        glowReference = glowReference,
                        fireflyGlowModel = fireflyGlowModel,
                        probeView = probeView,
                        reorderedReferenceVsNative = reorderedReferenceVsNative,
                        reorderedReferenceVsUpstream = reorderedReferenceVsUpstream,
                        faceDifferences = faceDifferences,
                        transformNames = transformNames,
                        sampleProbes = sampleProbes,
                        partialScaleReference = partialScaleReference,
                    ))
                } finally {
                    if (scaleViewportFramebuffer != 0) {
                        glDeleteRenderbuffers(scaleViewportDepth); glDeleteTextures(scaleViewportColor); glDeleteFramebuffers(scaleViewportFramebuffer)
                    }
                    if (scaleFramebuffer != 0) {
                        glDeleteRenderbuffers(scaleDepth); glDeleteTextures(scaleColor); glDeleteFramebuffers(scaleFramebuffer)
                    }
                    if (diagnosticFramebuffer != 0) {
                        glBindFramebuffer(GL_FRAMEBUFFER, 0)
                        glDeleteRenderbuffers(diagnosticDepth); glDeleteTextures(diagnosticColor); glDeleteFramebuffers(diagnosticFramebuffer)
                    }
                    normalProbe?.close()
                    packedLightProbe?.close()
                    minecraftEyes?.close()
                    system.shader.shader = null
                    if (bufferLoaded) buffer.unload() else if (buffer.state == GpuBufferStates.PREPARING) buffer.drop() else memFree(buffer.data)
                    if (shaderLoaded) native.unload()
                }
            } finally {
                mirrorModel?.mesh?.let { if (it.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) it.unload() else it.drop() }
                layerControlModel?.mesh?.let { if (it.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) it.unload() else it.drop() }
                fireflyGlowModel?.mesh?.let { if (it.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) it.unload() else it.drop() }
                glowModels?.forEach { if (it.mesh.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) it.mesh.unload() else it.mesh.drop() }
                if (meshLoaded) model.mesh.unload() else model.mesh.drop()
            }
        } finally {
            featureLoader?.skeletal?.unload()
            if (featureLoader != null) context.session.contentFidelity.close()
            featureParser?.close(); featureRegistration?.close()
            textureArray.unload()
        }
        check(system.resources.snapshot().live == 0) { "Candidate capture leaked resources" }
    }

    private fun resource(path: String) = requireNotNull(javaClass.classLoader.getResourceAsStream("assets/minosoft/$path")).use { it.readBytes() }
    private fun bounded(path: Path): ByteArray {
        require(!Files.isSymbolicLink(path) && !Files.isSymbolicLink(path.parent) && Files.isRegularFile(path) && Files.size(path) in 1..16L * 1024 * 1024)
        return Files.readAllBytes(path).also { require(it.size in 1..16 * 1024 * 1024) }
    }
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun captureImplementationHash(repository: Path): String {
        val sources = listOf(
            "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateRenderTest.kt",
            "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateAuthoredKeys.kt",
            "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureDiagnostics.kt",
            "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureReport.kt",
            "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureRenderSession.kt",
            "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureRenderState.kt",
        )
        val payload = sources.joinToString(separator = "") { source ->
            "$source\u0000${hash(Files.readAllBytes(repository.resolve(source)))}\n"
        }.toByteArray(Charsets.UTF_8)
        return hash(payload)
    }
    companion object { private const val SIZE = 256 }
}

/** The fixed-camera capture must not treat an unexpectedly empty large mesh as valid. */
internal enum class SparseCandidateFrame { COLLAPSED, SMALL, INVALID }
internal fun classifySparseCandidateFrame(pixels: Int, collapsed: Boolean, projectedArea: Double, standardCamera: Boolean): SparseCandidateFrame {
    if (pixels !in 0..10 || !projectedArea.isFinite() || projectedArea < 0.0) return SparseCandidateFrame.INVALID
    if (pixels == 0 && collapsed) return SparseCandidateFrame.COLLAPSED
    if (standardCamera && ((pixels > 0 && projectedArea <= 80.0) || (pixels == 0 && projectedArea < .01))) return SparseCandidateFrame.SMALL
    return SparseCandidateFrame.INVALID
}
