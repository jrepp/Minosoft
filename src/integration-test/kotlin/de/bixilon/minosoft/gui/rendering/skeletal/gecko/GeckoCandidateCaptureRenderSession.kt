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

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinding
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture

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
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.session.SessionDataPackManager
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader

internal class GeckoCandidateCaptureRenderSession(
    private val environment: GeckoCandidateCaptureRenderEnvironment,
    private val settings: GeckoCandidateCaptureRenderSettings,
    private val evidence: GeckoCandidateCaptureRenderEvidence,
    private val callbacks: GeckoCandidateCaptureRenderCallbacks,
) {
    private companion object { const val SIZE = 256 }

    fun renderViews() {
        val context = environment.context
        val system = environment.system
        val binding = environment.binding
        val model = environment.model
        val texture = environment.texture
        val native = environment.native
        val buffer = environment.buffer
        val featureModel = environment.featureModel
        val featureRenderer = environment.featureRenderer
        val layerControlResource = environment.layerControlResource
        val layerControlTexture = environment.layerControlTexture
        val layerControlModel = environment.layerControlModel
        val mirrorModel = environment.mirrorModel
        val fireflyGlowBytes = environment.fireflyGlowBytes
        val glowMaskBytes = environment.glowMaskBytes
        val fireflyGlowTexture = environment.fireflyGlowTexture
        val fireflyGlowModel = environment.fireflyGlowModel
        val glowModels = environment.glowModels
        val glowTextures = environment.glowTextures
        val units = environment.units
        val fallback = environment.fallback
        var minecraftEyes = environment.minecraftEyes
        var normalProbe = environment.normalProbe
        var packedLightProbe = environment.packedLightProbe
        val views = settings.views
        val diagnosticReference = settings.diagnosticReference
        val rawVertices = settings.rawVertices
        val reference = settings.reference
        val scaleGeometryOnly = settings.scaleGeometryOnly
        val previewReferenceCheck = settings.previewReferenceCheck
        val experimentalGameDepth = settings.experimentalGameDepth
        val experimentalGuiScale = settings.experimentalGuiScale
        val experimentalGuiModelScale = settings.experimentalGuiModelScale
        val experimentalGuiUlpBias = settings.experimentalGuiUlpBias
        val fullViewport = settings.fullViewport
        val waveUvProbe = settings.waveUvProbe
        val probeView = settings.probeView
        val partialScaleReference = settings.partialScaleReference
        val scaleDepthExperiment = settings.scaleDepthExperiment
        val genericLocalExperiment = settings.genericLocalExperiment
        val scaleViewport = settings.scaleViewport
        val quadStageBytes = settings.quadStageBytes
        val scalePackedNormals = settings.scalePackedNormals
        val excludedScaleFrames = settings.excludedScaleFrames
        val isolationFramebuffer = settings.isolationFramebuffer
        val scaleFramebuffer = settings.scaleFramebuffer
        val scaleViewportFramebuffer = settings.scaleViewportFramebuffer
        val frames = evidence.frames
        var fireflyEntityStream = evidence.fireflyEntityStream
        val bounds = evidence.bounds
        var isolationRasterState = evidence.isolationRasterState
        val collapsedGeometry = evidence.collapsedGeometry
        val projectedAreas = evidence.projectedAreas
        val smallProjectedFrames = evidence.smallProjectedFrames
        val emptyCollapsedFrames = evidence.emptyCollapsedFrames
        val instances = evidence.instances
        val facingControls = evidence.facingControls
        val localPoints = evidence.localPoints
        val localUvs = evidence.localUvs
        val localOffsets = evidence.localOffsets
        val faceAssignments = evidence.faceAssignments
        val faceAmbiguities = evidence.faceAmbiguities
        val faceDifferences = evidence.faceDifferences
        var reorderedReferenceVsNative = evidence.reorderedReferenceVsNative
        var reorderedReferenceVsUpstream = evidence.reorderedReferenceVsUpstream
        val flippedFaceDifferences = evidence.flippedFaceDifferences
        val sampleProbes = evidence.sampleProbes
        val faceDepthProbes = evidence.faceDepthProbes
        val vertexProbes = evidence.vertexProbes
        val guiVertexProbes = evidence.guiVertexProbes
        val uvErrors = evidence.uvErrors
        val previewVertexErrors = evidence.previewVertexErrors
        val matchedQuads = evidence.matchedQuads
        val diagonalDifferences = evidence.diagonalDifferences
        val transformNames = evidence.transformNames
        val normalProbeSamples = evidence.normalProbeSamples
        val scaleLightSamples = evidence.scaleLightSamples
        fun sampleIsolationDepth(label: String) = callbacks.sampleIsolationDepth(label)
        fun flippedDiagonal(firstOffset: Int) = callbacks.flippedDiagonal(firstOffset)
        fun source(path: String) = callbacks.source(path)
        fun bounded(path: Path) = callbacks.bounded(path)
                    for (view in views) {
                        val instance = SkeletalInstance(context, model, model.transform.instance())
                        instance.transform.reset()
                        if (view.clip != null) {
                            if (System.getProperty("gecko.naturalistFixture") in setOf("true", "alligator")) {
                                instance.neutralAnimation.expressionContext = de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState(view.seconds).expressionContext()
                            }
                            if (view.authoredSeconds == null) {
                                instance.neutralAnimation.play(view.clip, restart = true)
                                instance.neutralAnimation.draw(view.seconds.toDouble().seconds)
                            } else {
                                instance.neutralAnimation.sampleTimeline(view.clip, view.authoredSeconds)
                            }
                        }
                        instance.update(Vec3f(0f, Math.toRadians(view.yaw.toDouble()).toFloat(), 0f))
                        instance.transform.transform(instance.matrix.unsafe)
                        if (diagnosticReference && System.getProperty("gecko.naturalistFixture") !in setOf("true", "alligator")) {
                            // Negative control: apply view yaw separately to the
                            // already standing-facing mesh, as the previous native
                            // path did. This diagnostic never replaces native output.
                            val control = SkeletalInstance(context, model, model.transform.instance())
                            control.transform.reset()
                            if (view.clip != null) {
                                control.neutralAnimation.play(view.clip, restart = true)
                                control.neutralAnimation.draw(view.seconds.toDouble().seconds)
                            }
                            val half = Math.toRadians(view.yaw.toDouble()).toFloat() * 0.5f
                            val q = kotlin.math.sin(half)
                            var w = kotlin.math.sqrt(1f - q * q)
                            val shifted = half + (Math.PI / 2).toFloat()
                            var wrapped = shifted - (shifted / (2 * Math.PI).toFloat()).toInt() * (2 * Math.PI).toFloat()
                            if (wrapped < 0f) wrapped += (2 * Math.PI).toFloat()
                            if (wrapped >= Math.PI.toFloat()) w = -w
                            val diagonal = w * w - q * q
                            val sine = q * w + q * w
                            control.matrix.clearAssign()
                            control.matrix[0, 0] = diagonal; control.matrix[2, 0] = -sine
                            control.matrix[0, 2] = sine; control.matrix[2, 2] = diagonal
                            control.matrix[1, 1] = w * w + q * q
                            control.transform.transform(control.matrix.unsafe)
                            facingControls[view.file] = control
                        }
                        val transforms = mutableMapOf<Int, TransformInstance>()
                        val visibleCubes = mutableMapOf<Int, Boolean>()
                        fun collect(node: TransformInstance, parentVisible: Boolean, path: String) {
                            val visible = parentVisible && node.visible
                            transforms[node.id] = node; visibleCubes[node.id] = visible && !node.hidden
                            transformNames[node.id] = path
                            node.children.forEach { (name, child) -> collect(child, visible, "$path/$name") }
                        }
                        collect(instance.transform, true, "root")
                        if ((scaleGeometryOnly || previewReferenceCheck) && view.yaw == 0) {
                            previewVertexErrors[view.file] = GeckoCandidateCaptureDiagnostics.verifyPreviewVertices(model, texture, view.clip, view.seconds, requireNotNull(reference)[view.file])
                        }
                        if (rawVertices != null) {
                            val stride = model.mesh.buffer.struct.floats
                            require(rawVertices.size % stride == 0)
                            val offsets = (rawVertices.indices step stride).filter { offset ->
                                val transformId = (rawVertices[offset + 5].toRawBits() ushr 12) and 0x7f
                                visibleCubes[transformId] == true
                            }
                            localOffsets[view.file] = offsets
                            localUvs[view.file] = offsets.map { offset ->
                                val transformId = (rawVertices[offset + 5].toRawBits() ushr 12) and 0x7f
                                val point = requireNotNull(transforms[transformId]).matrix.unsafe * Vec3f(rawVertices[offset], rawVertices[offset + 1], rawVertices[offset + 2])
                                point to (rawVertices[offset + 3] to rawVertices[offset + 4])
                            }
                        }
                        val points = model.preview.quads.filter { visibleCubes[it.transform] == true }.flatMap { quad ->
                            val matrix = requireNotNull(transforms[quad.transform]).matrix.unsafe
                            (0 until 4).map { i -> matrix * Vec3f(quad.positions[i * 3], quad.positions[i * 3 + 1], quad.positions[i * 3 + 2]) }
                        }
                        if (diagnosticReference) localPoints[view.file] = points
                        if (points.isEmpty()) throw SkipException("Candidate has no visible cubes in the sampled pose")
                        // An intentionally zero-scale pose can reduce every
                        // triangle to a line or point. Keep that state as
                        // evidence, but never excuse an empty nondegenerate mesh.
                        fun areaSquared(a: Vec3f, b: Vec3f, c: Vec3f): Double {
                            val ux = (b.x-a.x).toDouble(); val uy = (b.y-a.y).toDouble(); val uz = (b.z-a.z).toDouble()
                            val vx = (c.x-a.x).toDouble(); val vy = (c.y-a.y).toDouble(); val vz = (c.z-a.z).toDouble()
                            val x = uy*vz-uz*vy; val y = uz*vx-ux*vz; val z = ux*vy-uy*vx
                            return x*x+y*y+z*z
                        }
                        if (points.chunked(4).all { q -> q.size == 4 && areaSquared(q[0],q[1],q[2]) < 1e-20 && areaSquared(q[0],q[2],q[3]) < 1e-20 })
                            collapsedGeometry += view.file
                        fun projectedArea(a: Vec3f, b: Vec3f, c: Vec3f): Double =
                            kotlin.math.abs((b.x-a.x).toDouble() * (c.y-a.y) - (b.y-a.y).toDouble() * (c.x-a.x)) / 2.0
                        projectedAreas[view.file] = points.chunked(4).sumOf { q -> projectedArea(q[0],q[1],q[2]) + projectedArea(q[0],q[2],q[3]) }

                        val min = Vec3f(points.minOf { it.x }, points.minOf { it.y }, points.minOf { it.z })
                        val max = Vec3f(points.maxOf { it.x }, points.maxOf { it.y }, points.maxOf { it.z })
                        val referenceRows = reference?.get(view.file)
                        val combinedMin = if (referenceRows == null) min else Vec3f(minOf(min.x, referenceRows.minOf { it[0].floatValue() }), minOf(min.y, referenceRows.minOf { it[1].floatValue() }), minOf(min.z, referenceRows.minOf { it[2].floatValue() }))
                        val combinedMax = if (referenceRows == null) max else Vec3f(maxOf(max.x, referenceRows.maxOf { it[0].floatValue() }), maxOf(max.y, referenceRows.maxOf { it[1].floatValue() }), maxOf(max.z, referenceRows.maxOf { it[2].floatValue() }))
                        bounds[view.file] = listOf(combinedMin.x, combinedMin.y, combinedMin.z, combinedMax.x, combinedMax.y, combinedMax.z)
                        require(listOf(min.x, min.y, min.z, max.x, max.y, max.z).all(Float::isFinite)) { "Non-finite candidate bounds" }
                        instances[view.file] = instance
                    }
                    val min = Vec3f(bounds.values.minOf { it[0] }, bounds.values.minOf { it[1] }, bounds.values.minOf { it[2] })
                    val max = Vec3f(bounds.values.maxOf { it[3] }, bounds.values.maxOf { it[4] }, bounds.values.maxOf { it[5] })
                    val extent = max - min
                    val span = maxOf(extent.x, extent.y, extent.z)
                    require(span.isFinite() && span > 0.000001f) { "Invalid candidate bounds" }
                    val ladderCameraPath = System.getProperty("gecko.ladderCameraManifest")?.let(Path::of)
                    val ladderCameraBytes = ladderCameraPath?.let(::bounded)
                    evidence.ladderCameraBytes = ladderCameraBytes
                    val ladderCameraBounds = ladderCameraBytes?.let { bytes ->
                        val camera = Jackson.MAPPER.readTree(bytes)
                        require(camera["schema"]?.asInt() == 1 && !camera.has("experimentalGameDepth") && !camera.has("experimentalLadderCamera"))
                        val entries = requireNotNull(camera["bounds"])
                        require(entries.isObject && entries.size() in 1..68)
                        entries.map { row ->
                            require(row.isArray && row.size() == 6 && row.all { it.isNumber && it.floatValue().isFinite() })
                            row.map { it.floatValue() }
                        }
                    }
                    val cameraMin = ladderCameraBounds?.let { rows -> Vec3f(rows.minOf { it[0] }, rows.minOf { it[1] }, rows.minOf { it[2] }) } ?: min
                    val cameraMax = ladderCameraBounds?.let { rows -> Vec3f(rows.maxOf { it[3] }, rows.maxOf { it[4] }, rows.maxOf { it[5] }) } ?: max
                    val cameraExtent = cameraMax - cameraMin
                    val cameraSpan = maxOf(cameraExtent.x, cameraExtent.y, cameraExtent.z)
                    require(cameraSpan.isFinite() && cameraSpan > 0.000001f)
                    val center = (cameraMin + cameraMax) / 2.0f
                    val scale = 1.7f / cameraSpan
                    evidence.scale = scale
                    val projection = MMat4f().apply { clearAssign(); scaleAssign(Vec3f(scale, scale, -scale * 0.25f)); translateAssign(-center) }
                    fullViewport?.remap(projection)
                    native.setMat4f("uViewProjectionMatrix", projection.unsafe)
                    if (experimentalGameDepth) {
                        native.setFloat("uReferenceGuiModelScale", experimentalGuiModelScale ?: (128f * scale / experimentalGuiScale))
                        native.setInt("uReferenceGuiUlpBias", experimentalGuiUlpBias)
                        val referenceProjection = MMat4f().apply { clearAssign(); this[2, 2] = -0.0001f; this[2, 3] = -1.1f }
                        val referenceModelView = MMat4f().apply { clearAssign(); translateAssign(Vec3f(0f, 0f, -11000f)) }
                        native.setMat4f("uReferenceProjection", referenceProjection.unsafe)
                        native.setMat4f("uReferenceModelView", referenceModelView.unsafe)
                    }
                    fun readFrame(cropX: Int = fullViewport?.cropX ?: 0, cropY: Int = fullViewport?.cropY ?: 0): BufferedImage {
                        return callbacks.readFrame(cropX, cropY)
                    }
                    val identity = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()).instance().apply { reset(); transform(MMat4f().apply { clearAssign() }.unsafe) }
                    var gpuUniformReadbacks = 0
                    var rangedDrawVerified = false
                    var productionStreamDrawVerified = false
                    var productionStreamPackedNormals = emptyList<List<Int>>()
                    val vertex = "rendering/shader/skeletal/normal/normal.vsh"
                    for (view in views) {
                        if (scaleGeometryOnly) native.setInt("uSkeletalUnshaded", 1)
                        requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                        // Read the actual production OpenGL buffer, not just the
                        // CPU staging array, before the mesh consumes it.
                        val glBuffer = buffer as de.bixilon.minosoft.gui.rendering.system.opengl.buffer.uniform.OpenGlUniformBuffer
                        glBuffer.bind()
                        val uploaded = BufferUtils.createFloatBuffer(model.transformCount * 16)
                        glGetBufferSubData(GL_UNIFORM_BUFFER, 0L, uploaded)
                        for (component in 0 until model.transformCount * 16) {
                            check(uploaded.get(component).toRawBits() == buffer.data.get(component).toRawBits()) {
                                "GPU skeletal matrix upload differs in ${view.file} at float $component"
                            }
                        }
                        gpuUniformReadbacks++
                        glClearColor(0.12f, 0.15f, 0.2f, 1.0f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                        model.mesh.draw()
                        val frame = readFrame()
                        if (scaleGeometryOnly && view.file == "clip-1-sample-3.png") {
                            val entities = EntityRendererTestUtil.create()
                            context::camera.forceSet(entities.context.camera)
                            context::light.forceSet(entities.context.light)
                            context::textures.forceSet(entities.context.textures)
                            context::thread.forceSet(Thread.currentThread())
                            val faceBuffer = system.createFloatUniformBuffer(memAllocFloat(1024 * 4))
                            val streamVertex = NativeShaderSource(ResourceLocation("acceptance", "stream-test.vsh"), """#version 330 core
layout (location = 0) in vec3 vinPosition;
layout (location = 2) in float vinTransformNormal;
out vec3 finFragmentPosition;
#define MINOSOFT_SKELETAL_FULL_NORMAL
#include "minosoft:skeletal/vertex"
void main() { run_skeletal(floatBitsToUint(vinTransformNormal), vinPosition); }
""".trimIndent())
                            val streamFragment = NativeShaderSource(ResourceLocation("acceptance", "stream-test.fsh"), """#version 330 core
in vec4 finTintColor;
out vec4 outputColor;
void main() { outputColor = finTintColor; }
""".trimIndent())
                            val streamNative = system.shader.createGraphics(vertex = streamVertex, tessellationControl = null, tessellationEvaluation = null, geometry = null, fragment = streamFragment, patchVertices = null)
                            val streamShader = de.bixilon.minosoft.gui.rendering.skeletal.shader.LightmapSkeletalShader(streamNative, buffer, faceBuffer)
                            val manager = SkeletalManager::class.java.allocate()
                            manager::buffer.forceSet(buffer); manager::geckoFaceNormals.forceSet(faceBuffer)
                            context::skeletal.forceSet(manager)
                            val current = requireNotNull(instances[view.file])
                            val subject = SkeletalInstance(context, model, current.transform)
                            subject.matrix.set(current.matrix.unsafe)
                            var faceBufferLoaded = false; var streamShaderLoaded = false
                            try {
                                faceBuffer.init(); faceBufferLoaded = true
                                streamShader.load(); streamShaderLoaded = true; streamShader.viewProjectionMatrix = projection.unsafe
                                subject.load()
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                subject.drawMesh(streamShader, model.mesh, geckoBlockLighting = true)
                                val streamed = readFrame()
                                val expected = subject.transform.geckoReferenceMeshNormals(
                                    geckoReferenceInitialNormal(context.camera.matrix.viewMatrix, subject.matrix.unsafe), model.geckoFaceNormalSources)
                                val glFaces = faceBuffer as de.bixilon.minosoft.gui.rendering.system.opengl.buffer.uniform.OpenGlUniformBuffer
                                glFaces.bind()
                                val uploadedFaces = BufferUtils.createFloatBuffer(expected.size * 4)
                                glGetBufferSubData(GL_UNIFORM_BUFFER, 0L, uploadedFaces)
                                for (face in expected.indices) for (axis in 0..2) {
                                    val value = expected[face][axis]
                                    val packed = if (value.isNaN()) 0 else (value.coerceIn(-1f, 1f) * 127f).toInt()
                                    require(uploadedFaces.get(face * 4 + axis) == packed / 127f) { "Production face buffer upload differs" }
                                    require(packed == requireNotNull(scalePackedNormals)[view.file][face * 4][axis].intValue()) {
                                        "Production face normal differs from reference at face $face axis $axis"
                                    }
                                }
                                productionStreamPackedNormals = expected.indices.map { face ->
                                    (0..2).map { axis -> kotlin.math.round(uploadedFaces.get(face * 4 + axis) * 127f).toInt() }
                                }
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                subject.drawMesh(streamShader, model.mesh, geckoBlockLighting = false)
                                val fallback = readFrame()
                                require((0 until SIZE * SIZE).any { streamed.getRGB(it % SIZE, it / SIZE) != fallback.getRGB(it % SIZE, it / SIZE) }) { "Production stream did not change the reflected draw" }
                                val firstSource = model.geckoFaceNormalSources.first()
                                val sourceData = requireNotNull(rawVertices)
                                val stride = model.mesh.buffer.struct.floats
                                val positions = FloatArray(12) { index -> sourceData[(index / 3) * stride + index % 3] }
                                val uvs = FloatArray(8) { index -> sourceData[(index / 2) * stride + 3 + index % 2] }
                                val bakedNormal = Vec3f(sourceData[13], sourceData[14], sourceData[15])
                                val builder = SkeletalMesh(context)
                                repeat(1025) { index ->
                                    val faceSource = if (index == 1024) firstSource.source.copy(referenceFaceNormal = -firstSource.source.referenceFaceNormal) else firstSource.source
                                    builder.addGeckoQuad(positions, UnpackedUVArray(uvs), firstSource.transform, bakedNormal, texture,
                                        firstSource.path, firstSource.normalMask, false, faceSource)
                                }
                                val largeMesh = builder.bake()
                                val largeModel = model.copy(mesh = largeMesh, geckoFaceNormalSources = builder.geckoFaceNormalSources.toList())
                                val largeSubject = SkeletalInstance(context, largeModel, current.transform)
                                largeSubject.matrix.set(current.matrix.unsafe)
                                var largeMeshLoaded = false
                                try {
                                    largeMesh.load(); largeMeshLoaded = true; largeSubject.load()
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    largeSubject.drawMesh(streamShader, largeMesh, geckoBlockLighting = true)
                                    require(streamShader.geckoFaceNormalBase == 1024) { "Second normal batch was not drawn" }
                                    val last = largeSubject.transform.geckoReferenceMeshNormals(
                                        geckoReferenceInitialNormal(context.camera.matrix.viewMatrix, largeSubject.matrix.unsafe), largeModel.geckoFaceNormalSources).last()
                                    glFaces.bind(); val finalBatch = BufferUtils.createFloatBuffer(4); glGetBufferSubData(GL_UNIFORM_BUFFER, 0L, finalBatch)
                                    for (axis in 0..2) {
                                        val value = last[axis]
                                        val packed = if (value.isNaN()) 0 else (value.coerceIn(-1f, 1f) * 127f).toInt()
                                        require(finalBatch.get(axis) == packed / 127f) { "Second normal batch upload differs" }
                                    }
                                } finally {
                                    if (largeSubject.state == de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates.LOADED) largeSubject.unload()
                                    if (largeMeshLoaded) largeMesh.unload() else largeMesh.drop()
                                }
                                GeckoCandidateCaptureDiagnostics.verifyLocalLitBatch(context, buffer, faceBuffer, streamShader, current, model, firstSource, positions, uvs, bakedNormal, texture, { readFrame() }, frames)
                                productionStreamDrawVerified = true
                            } finally {
                                if (subject.state == de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates.LOADED) subject.unload()
                                if (streamShaderLoaded) streamShader.unload()
                                if (faceBufferLoaded) faceBuffer.unload()
                                system.shader.shader = object : Shader(native) {}
                                native.setMat4f("uViewProjectionMatrix", projection.unsafe)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                                model.mesh.draw()
                            }
                        }
                        if (scaleGeometryOnly && view.file == "yaw-0.png") {
                            val perQuad = when (model.mesh.buffer.primitive) {
                                de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes.TRIANGLE -> 6
                                de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes.QUAD -> 4
                                else -> error("Unexpected skeletal mesh primitive")
                            }
                            val split = 6 * perQuad
                            require(model.mesh.buffer.vertices == 12 * perQuad)
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            model.mesh.drawRange(0, split)
                            val partial = readFrame()
                            require((0 until SIZE * SIZE).any { partial.getRGB(it % SIZE, it / SIZE) != frame.getRGB(it % SIZE, it / SIZE) }) { "Ranged draw negative control was not visible" }
                            model.mesh.drawRange(split, model.mesh.buffer.vertices - split)
                            val combined = readFrame()
                            require((0 until SIZE * SIZE).all { combined.getRGB(it % SIZE, it / SIZE) == frame.getRGB(it % SIZE, it / SIZE) }) { "Split ranged draws differ from full mesh" }
                            rangedDrawVerified = true
                        }
                        if (scaleDepthExperiment && view.file == probeView && quadStageBytes != null) {
                            val control = Jackson.MAPPER.readTree(quadStageBytes)["nativeSequentialControl"]
                            if (control != null) {
                                require(control["bone"]?.asText() == "arm" && control["clip"]?.asText() == view.clip &&
                                    kotlin.math.abs(control["seconds"].floatValue() - view.seconds) < 0.000001f)
                                val matrix = control["matrixColumnMajor"]
                                require(matrix?.isArray == true && matrix.size() == 16 && matrix.all { it.isNumber && it.floatValue().isFinite() })
                                val id = transformNames.entries.single { it.value == "root/root/arm" }.key
                                require(id in 0 until model.transformCount)
                                for (component in 0 until 16) buffer.data.put(id * 16 + component, matrix[component].floatValue())
                                buffer.upload(0, model.transformCount * 16 - 1)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                frames["native-sequential-bone.png"] = readFrame()
                                requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                            }
                        }
                        val background = frame.getRGB(0, 0)
                        val visiblePixels = (0 until SIZE * SIZE).count { frame.getRGB(it % SIZE, it / SIZE) != background }
                        if (visiblePixels <= 10) {
                            val pixelArea = projectedAreas.getValue(view.file) * scale * scale * SIZE * SIZE / 4.0
                            when (classifySparseCandidateFrame(visiblePixels, view.file in collapsedGeometry, pixelArea, fullViewport == null && !experimentalGameDepth || scaleDepthExperiment)) {
                                SparseCandidateFrame.COLLAPSED -> emptyCollapsedFrames += view.file
                                SparseCandidateFrame.SMALL -> smallProjectedFrames += view.file
                                SparseCandidateFrame.INVALID -> error("Candidate view is unexpectedly empty: ${view.label}; pixels=$visiblePixels projectedTriangleAreaPixels=$pixelArea")
                            }
                        }
                        frames[view.file] = frame
                        if (scaleGeometryOnly && !scaleDepthExperiment) {
                            val priorDepth = glGetInteger(GL_DEPTH_FUNC)
                            try {
                                for ((label, function) in listOf("less" to GL_LESS, "lequal" to GL_LEQUAL)) {
                                    glDepthFunc(function)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                    frames["scale-depth-$label-${view.file}"] = readFrame()
                                }
                                glBindFramebuffer(GL_FRAMEBUFFER, scaleFramebuffer)
                                for ((label, function) in listOf("float-less" to GL_LESS, "float-lequal" to GL_LEQUAL)) {
                                    glDepthFunc(function)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                    frames["scale-depth-$label-${view.file}"] = readFrame()
                                }
                                if (scaleViewport != null) {
                                    val remapped = MMat4f().apply { set(projection.unsafe); scaleViewport.remap(this) }
                                    glBindFramebuffer(GL_FRAMEBUFFER, scaleViewportFramebuffer); glViewport(0, 0, scaleViewport.width, scaleViewport.height)
                                    native.setMat4f("uViewProjectionMatrix", remapped.unsafe); glDepthFunc(GL_LEQUAL)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                    frames["scale-full-viewport-${view.file}"] = readFrame(scaleViewport.cropX, scaleViewport.cropY)
                                }
                            } finally {
                                glBindFramebuffer(GL_FRAMEBUFFER, isolationFramebuffer); glViewport(0, 0, SIZE, SIZE)
                                native.setMat4f("uViewProjectionMatrix", projection.unsafe); glDepthFunc(priorDepth)
                            }
                        }
                        if ((view.file == "yaw-0.png" || view.clip != null) && System.getProperty("gecko.unshadedControl") == "true") {
                            // Test-only lighting control. Keep the production view above intact.
                            native.setInt("uSkeletalUnshaded", 1)
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            model.mesh.draw()
                            frames["unshaded-${view.file}"] = readFrame()
                            if (view.file == "yaw-0.png" && System.getProperty("gecko.triggerApiControl") == "true") {
                                // Diagnostic two-pass opaque tint layer, mirroring the game test's explicit LEQUAL state.
                                val priorDepth = glGetInteger(GL_DEPTH_FUNC)
                                try {
                                    glDepthFunc(GL_LEQUAL)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    model.mesh.draw()
                                    native.setVec4f("uTintColor", Vec4f(0f, 1f, 0f, 1f))
                                    model.mesh.draw()
                                    frames["live-layer-tinted.png"] = readFrame()
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    native.setVec4f("uTintColor", Vec4f(1f))
                                    model.mesh.draw()
                                    glEnable(GL_BLEND)
                                    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
                                    glDepthMask(false)
                                    native.setVec4f("uTintColor", Vec4f(0f, 1f, 0f, 128f / 255f))
                                    model.mesh.draw()
                                    frames["live-layer-translucent.png"] = readFrame()
                                    for ((label, colors) in listOf(
                                        "green-red" to listOf(Vec4f(0f, 1f, 0f, 128f / 255f), Vec4f(1f, 0f, 0f, 128f / 255f)),
                                        "red-green" to listOf(Vec4f(1f, 0f, 0f, 128f / 255f), Vec4f(0f, 1f, 0f, 128f / 255f)),
                                    )) {
                                        glDepthMask(true); glDisable(GL_BLEND)
                                        native.setVec4f("uTintColor", Vec4f(1f))
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                        glEnable(GL_BLEND); glDepthMask(false)
                                        for (color in colors) { native.setVec4f("uTintColor", color); model.mesh.draw() }
                                        frames["live-layer-$label.png"] = readFrame()
                                    }
                                    glDepthMask(true); glDisable(GL_BLEND)
                                    native.setVec4f("uTintColor", Vec4f(1f))
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                    glEnable(GL_BLEND); glDepthMask(false)
                                    requireNotNull(layerControlModel).mesh.draw()
                                    frames["live-layer-texture.png"] = readFrame()
                                    glDepthMask(true); glDisable(GL_BLEND)
                                } finally {
                                    native.setVec4f("uTintColor", Vec4f(1f))
                                    glDepthMask(true); glDisable(GL_BLEND)
                                    glDepthFunc(priorDepth)
                                }
                            }
                            if (view.file == "clip-1-sample-2.png" && System.getProperty("gecko.quadIsolation") == "true") {
                                val priorDepth = glGetInteger(GL_DEPTH_FUNC)
                                try {
                                    for ((label, function) in listOf("less" to GL_LESS, "lequal" to GL_LEQUAL)) {
                                        glDepthFunc(function)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                        frames["unshaded-full-depth-$label.png"] = readFrame()
                                    }
                                } finally { glDepthFunc(priorDepth) }
                            }
                            native.setInt("uSkeletalUnshaded", 0)
                        }
                        mirrorModel?.let { controlModel ->
                            val control = SkeletalInstance(context, controlModel, controlModel.transform.instance())
                            control.transform.copyRenderedPoseFrom(requireNotNull(instances[view.file]).transform)
                            control.transform.pack(buffer.data); buffer.upload(0, controlModel.transformCount * 16 - 1)
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); controlModel.mesh.draw()
                            frames["mirror-control-${view.file}"] = readFrame()
                            requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                        }
                        facingControls[view.file]?.let { control ->
                            control.transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                            frames["facing-control-${view.file}"] = readFrame()
                            requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                        }
                        val rows = reference?.get(view.file) ?: continue
                        if (rawVertices != null) {
                            val variants = localUvs.getValue(view.file)
                            val errors = rows.map { row ->
                                val candidates = variants.filter { (point, _) ->
                                    val dx = point.x - row[0].floatValue(); val dy = point.y - row[1].floatValue(); val dz = point.z - row[2].floatValue()
                                    dx * dx + dy * dy + dz * dz < 0.00000001f
                                }
                                require(candidates.isNotEmpty())
                                val u = texture.transformU(row[3].floatValue()); val v = texture.transformV(row[4].floatValue())
                                candidates.minOf { (_, uv) -> maxOf(kotlin.math.abs(uv.first - u), kotlin.math.abs(uv.second - v)) }
                            }
                            val maximum = requireNotNull(errors.maxOrNull())
                            require(maximum <= 0.000001f) { "No position-matched native UV for ${view.file}: $maximum" }
                            uvErrors[view.file] = maximum
                            require(variants.size % 4 == 0 && variants.size == rows.size()) { "Native/reference vertex counts differ for ${view.file}" }
                            val localQuads = variants.chunked(4)
                            val refQuads = (0 until rows.size() step 4).map { offset -> (0..3).map { rows[offset + it] } }
                            fun vertexMatches(local: Pair<Vec3f, Pair<Float, Float>>, row: com.fasterxml.jackson.databind.JsonNode): Boolean {
                                val (point, uv) = local
                                val dx = point.x - row[0].floatValue(); val dy = point.y - row[1].floatValue(); val dz = point.z - row[2].floatValue()
                                return dx * dx + dy * dy + dz * dz < 0.00000001f &&
                                    kotlin.math.abs(uv.first - texture.transformU(row[3].floatValue())) <= 0.000001f &&
                                    kotlin.math.abs(uv.second - texture.transformV(row[4].floatValue())) <= 0.000001f
                            }
                            fun faceMatches(local: List<Pair<Vec3f, Pair<Float, Float>>>, ref: List<com.fasterxml.jackson.databind.JsonNode>): Boolean {
                                fun assign(vertex: Int, used: Int): Boolean {
                                    if (vertex == 4) return true
                                    return (0..3).any { i -> (used and (1 shl i)) == 0 && vertexMatches(local[i], ref[vertex]) && assign(vertex + 1, used or (1 shl i)) }
                                }
                                return assign(0, 0)
                            }
                            val candidates = refQuads.map { ref -> localQuads.indices.filter { faceMatches(localQuads[it], ref) } }
                            faceAmbiguities[view.file] = candidates.count { it.size > 1 }
                            val owners = IntArray(localQuads.size) { -1 }
                            fun assignQuad(ref: Int, seen: BooleanArray): Boolean {
                                for (local in candidates[ref]) {
                                    if (seen[local]) continue
                                    seen[local] = true
                                    if (owners[local] < 0 || assignQuad(owners[local], seen)) { owners[local] = ref; return true }
                                }
                                return false
                            }
                            require(refQuads.indices.all { assignQuad(it, BooleanArray(localQuads.size)) }) { "No one-to-one quad/UV correspondence for ${view.file}" }
                            matchedQuads[view.file] = refQuads.size
                            val opposite = owners.indices.count { local ->
                                val reference = refQuads[owners[local]]
                                val flipped = flippedDiagonal(localOffsets.getValue(view.file)[local * 4])
                                val first = reference.indices.filter { vertexMatches(localQuads[local][if (flipped) 1 else 0], reference[it]) }.toSet()
                                val third = reference.indices.filter { vertexMatches(localQuads[local][if (flipped) 3 else 2], reference[it]) }.toSet()
                                first.none { a -> third.any { b -> (a == 0 && b == 2) || (a == 2 && b == 0) } }
                            }
                            diagonalDifferences[view.file] = opposite
                            faceAssignments[view.file] = owners
                            if (view.file == "clip-1-sample-2.png" && System.getProperty("gecko.quadIsolation") == "true") {
                                // Compare the exact native quads matched to the two reference
                                // quads implicated by the game framebuffer diagnostic.
                                require(owners.size == 12 && owners.toSet() == (0 until 12).toSet())
                                val offsets = localOffsets.getValue(view.file).chunked(4)
                                val selections = linkedMapOf("quad7" to listOf(7), "quad9" to listOf(9),
                                    "quads7-9" to listOf(7, 9), "quads9-7" to listOf(9, 7),
                                    "without-quads7-9" to (0 until 12).filter { it != 7 && it != 9 })
                                native.setInt("uSkeletalUnshaded", 1)
                                try {
                                    requireNotNull(instances[view.file]).transform.pack(buffer.data)
                                    buffer.upload(0, model.transformCount * 16 - 1)
                                    if (experimentalGameDepth) {
                                        for (referenceIndex in listOf(7, 9)) {
                                            val localIndex = owners.indexOf(referenceIndex).also { require(it >= 0) }
                                            val quad = offsets[localIndex]
                                            val first = quad.first()
                                            val transformId = (rawVertices[first + 5].toRawBits() ushr 12) and 0x7f
                                            val positions = FloatArray(12)
                                            for (i in 0..3) for (axis in 0..2) positions[i * 3 + axis] = rawVertices[quad[i] + axis]
                                            val transform = FloatArray(16) { buffer.data.get(transformId * 16 + it) }
                                            val observed = GeckoVertexPrecisionProbe.captureGuiDepth(positions, transform,
                                                experimentalGuiModelScale ?: (128f * scale / experimentalGuiScale), experimentalGuiUlpBias)
                                            val nativeClip = GeckoVertexPrecisionProbe.capture(positions, transform, projection.unsafe._0.array.copyOf())
                                            val local = localUvs.getValue(view.file).subList(localIndex * 4, localIndex * 4 + 4)
                                            for (i in 0..3) {
                                                val (point, uv) = local[i]
                                                val referenceVertex = (0..3).filter { j ->
                                                    val row = rows[referenceIndex * 4 + j]
                                                    kotlin.math.abs(uv.first - texture.transformU(row[3].floatValue())) <= 0.000001f &&
                                                        kotlin.math.abs(uv.second - texture.transformV(row[4].floatValue())) <= 0.000001f
                                                }.minBy { j ->
                                                    val row = rows[referenceIndex * 4 + j]
                                                    val dx = point.x - row[0].floatValue(); val dy = point.y - row[1].floatValue(); val dz = point.z - row[2].floatValue()
                                                    dx * dx + dy * dy + dz * dz
                                                }
                                                guiVertexProbes += GeckoCaptureGuiVertexProbe(referenceIndex, referenceVertex, observed[i], nativeClip[i].copyOfRange(4, 8))
                                            }
                                        }
                                        require(guiVertexProbes.size == 8)
                                    }
                                    for ((label, selected) in selections) {
                                        val builder = SkeletalMesh(context)
                                        for (localIndex in selected.map { referenceIndex -> owners.indexOf(referenceIndex).also { require(it >= 0) } }) {
                                            val quad = offsets[localIndex]
                                            val first = quad.first()
                                            val packed = rawVertices[first + 5].toRawBits()
                                            val transformId = (packed ushr 12) and 0x7f
                                            val mask = (packed ushr 27) and 7
                                            val positions = FloatArray(12); val uv = FloatArray(8)
                                            for (i in 0..3) {
                                                val at = quad[i]
                                                for (axis in 0..2) positions[i * 3 + axis] = rawVertices[at + axis]
                                                uv[i * 2] = rawVertices[at + 3]; uv[i * 2 + 1] = rawVertices[at + 4]
                                            }
                                            val normal = Vec3f(rawVertices[first + 13], rawVertices[first + 14], rawVertices[first + 15])
                                            builder.addQuadWithNormalMaskAndDiagonal(positions, UnpackedUVArray(uv), transformId, normal,
                                                texture, "native-quad-control", mask, flippedDiagonal(first))
                                        }
                                        val selectedMesh = builder.bake(); var selectedLoaded = false
                                        try {
                                            selectedMesh.load(); selectedLoaded = true
                                            if (label == "quad7") isolationRasterState = GeckoRasterStateProbe.capture()
                                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); selectedMesh.draw()
                                            frames["unshaded-isolated-$label.png"] = readFrame()
                                            sampleIsolationDepth(label)
                                            if (label == "quads7-9" || label == "quads9-7") {
                                                val prior = glGetInteger(GL_DEPTH_FUNC)
                                                try {
                                                    for ((suffix, function) in listOf("less" to GL_LESS, "lequal" to GL_LEQUAL)) {
                                                        glDepthFunc(function)
                                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); selectedMesh.draw()
                                                        frames["unshaded-isolated-$label-$suffix.png"] = readFrame()
                                                        sampleIsolationDepth("$label-$suffix")
                                                    }
                                                } finally { glDepthFunc(prior) }
                                            }
                                        } finally { if (selectedLoaded) selectedMesh.unload() else selectedMesh.drop() }
                                    }
                                } finally {
                                    native.setInt("uSkeletalUnshaded", 0)
                                    requireNotNull(instances[view.file]).transform.pack(buffer.data)
                                    buffer.upload(0, model.transformCount * 16 - 1)
                                }
                            }
                            if ((scaleGeometryOnly || fireflyGlowBytes != null && view.file in setOf("yaw-135.png", "yaw-225.png", "yaw-315.png") || glowMaskBytes != null && view.file == probeView || fireflyGlowBytes == null && glowMaskBytes == null && (view.file in setOf("yaw-180.png", "yaw-270.png") || partialScaleReference && view.file == probeView)) && normalProbe != null) {
                                val offsets = localOffsets.getValue(view.file).chunked(4)
                                requireNotNull(instances[view.file]).transform.pack(buffer.data)
                                val identityMatrix = MMat4f().apply { clearAssign() }.unsafe._0.array.copyOf()
                                val nativeFaceNormals = if (scaleGeometryOnly) requireNotNull(instances[view.file]).transform.geckoReferenceMeshNormals(
                                    geckoReferenceInitialNormal(Math.toRadians(view.yaw.toDouble()).toFloat()), model.geckoFaceNormalSources) else emptyList()
                                for ((localIndex, referenceIndex) in owners.withIndex()) {
                                    val offset = offsets[localIndex].first()
                                    val packed = rawVertices[offset + 5].toRawBits()
                                    val transformId = (packed ushr 12) and 0x7f
                                    val mask = (packed ushr 27) and 7
                                    val transform = FloatArray(16) { buffer.data.get(transformId * 16 + it) }
                                    val localNormal = FloatArray(3) { rawVertices[offset + 13 + it] }
                                    val first = rows[referenceIndex * 4]
                                    val upstreamNormal = FloatArray(3) { first[5 + it].floatValue() }
                                    val localSample = normalProbe.sample(localNormal, transform, mask)
                                    val upstreamSample = normalProbe.sample(upstreamNormal, identityMatrix, 0)
                                    normalProbeSamples += GeckoCaptureNormalProbeSample(view.file, localIndex, referenceIndex, transformId, localSample, upstreamSample, localNormal, transform, upstreamNormal, mask)
                                    if (scaleGeometryOnly) {
                                        val vertexIndex = offset / model.mesh.buffer.struct.floats
                                        val source = model.geckoFaceNormalSources.single { it.firstVertex == vertexIndex }
                                        require(source.transform == transformId && source.normalMask == mask)
                                        val axes = listOf(Vec3f(-1f,0f,0f), Vec3f(1f,0f,0f), Vec3f(0f,0f,-1f),
                                            Vec3f(0f,0f,1f), Vec3f(0f,1f,0f), Vec3f(0f,-1f,0f))
                                        val face = source.source.referenceFaceNormal
                                        require((face - axes[referenceIndex % 6]).length() < .00001f) { "Retained source face normal differs" }
                                        val identity = floatArrayOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)
                                        val cube = de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceCubeNormal(identity, source.source.nativeCubeRotation)
                                        val sourceNormal = floatArrayOf(face.x, face.y, face.z)
                                        val rotated = FloatArray(3) { row -> (0..2).sumOf { column -> (cube[column * 3 + row] * sourceNormal[column]).toDouble() }.toFloat() }
                                        val actual = floatArrayOf(-localNormal[0], localNormal[1], -localNormal[2])
                                        require((0..2).all { kotlin.math.abs(rotated[it] - actual[it]) < .00001f }) { "Retained cube rotation differs from baked normal" }
                                        val packedRow = requireNotNull(scalePackedNormals)[view.file][referenceIndex * 4]
                                        require(packedRow.isArray && packedRow.size() == 3)
                                        val packedBytes = IntArray(3) { packedRow[it].intValue() }
                                        val evaluatedNormal = nativeFaceNormals[model.geckoFaceNormalSources.indexOf(source)]
                                        val actualBytes = IntArray(3) { axis ->
                                            val value = evaluatedNormal[axis]
                                            if (value.isNaN()) 0 else (value.coerceIn(-1f, 1f) * 127f).toInt()
                                        }
                                        require(actualBytes.contentEquals(packedBytes)) { "Native mesh normal history differs at ${view.file} quad $referenceIndex: ${actualBytes.toList()} != ${packedBytes.toList()}" }
                                        scaleLightSamples += GeckoCaptureScaleLightSample(view.file, localIndex, referenceIndex, packedBytes, actualBytes, requireNotNull(packedLightProbe).sample(packedBytes), localSample[3])
                                    }
                                }
                            }
                        }
                        val builder = SkeletalMesh(context)
                        for (offset in 0 until rows.size() step 4) {
                            val positions = FloatArray(12); val uvs = FloatArray(8)
                            val first = rows[offset]
                            val normal = Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue())
                            for (i in 0 until 4) {
                                val row = rows[offset + i]
                                require((5..7).all { kotlin.math.abs(row[it].floatValue() - first[it].floatValue()) < 0.00001f }) { "Reference quad normals differ" }
                                for (axis in 0..2) positions[i * 3 + axis] = row[axis].floatValue()
                                uvs[i * 2] = texture.transformU(row[3].floatValue()); uvs[i * 2 + 1] = texture.transformV(row[4].floatValue())
                            }
                            builder.addQuad(positions, UnpackedUVArray(uvs), 0, normal, texture, "geckolib-reference")
                        }
                        val mesh = builder.bake(); var loaded = false
                        try {
                            mesh.load(); loaded = true
                            identity.pack(buffer.data); buffer.upload(0, 15)
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw()
                            val upstream = readFrame()
                            if (scaleGeometryOnly && !scaleDepthExperiment) {
                                val priorDepth = glGetInteger(GL_DEPTH_FUNC)
                                try {
                                    glBindFramebuffer(GL_FRAMEBUFFER, scaleFramebuffer)
                                    for ((label, function) in listOf("float-less" to GL_LESS, "float-lequal" to GL_LEQUAL)) {
                                        glDepthFunc(function)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw()
                                        frames["upstream-scale-depth-$label-${view.file}"] = readFrame()
                                    }
                                    if (scaleViewport != null) {
                                        val remapped = MMat4f().apply { set(projection.unsafe); scaleViewport.remap(this) }
                                        glBindFramebuffer(GL_FRAMEBUFFER, scaleViewportFramebuffer); glViewport(0, 0, scaleViewport.width, scaleViewport.height)
                                        native.setMat4f("uViewProjectionMatrix", remapped.unsafe); glDepthFunc(GL_LEQUAL)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw()
                                        frames["upstream-scale-full-viewport-${view.file}"] = readFrame(scaleViewport.cropX, scaleViewport.cropY)
                                    }
                                } finally {
                                    glBindFramebuffer(GL_FRAMEBUFFER, isolationFramebuffer); glViewport(0, 0, SIZE, SIZE)
                                    native.setMat4f("uViewProjectionMatrix", projection.unsafe); glDepthFunc(priorDepth)
                                }
                            }
                            val upstreamPixels = (0 until SIZE * SIZE).count { upstream.getRGB(it % SIZE, it / SIZE) != background }
                            if (upstreamPixels <= 10 && partialScaleReference) {
                                // Assess the reference vertices independently of the native mesh.
                                val quads = rows.chunked(4)
                                fun triangle(q: List<com.fasterxml.jackson.databind.JsonNode>, a: Int, b: Int, c: Int): Pair<Double, Double> {
                                    val u = DoubleArray(3) { q[b][it].doubleValue() - q[a][it].doubleValue() }
                                    val v = DoubleArray(3) { q[c][it].doubleValue() - q[a][it].doubleValue() }
                                    val cross = doubleArrayOf(u[1]*v[2]-u[2]*v[1], u[2]*v[0]-u[0]*v[2], u[0]*v[1]-u[1]*v[0])
                                    return kotlin.math.abs(cross[2]) / 2.0 to cross.sumOf { it * it }
                                }
                                val triangles = quads.flatMap { listOf(triangle(it, 0, 1, 2), triangle(it, 0, 2, 3)) }
                                val area = triangles.sumOf { it.first } * scale * scale * SIZE * SIZE / 4.0
                                val collapsed = triangles.all { it.second < 1e-20 }
                                require(classifySparseCandidateFrame(upstreamPixels, collapsed, area, fullViewport == null && !experimentalGameDepth || scaleDepthExperiment) != SparseCandidateFrame.INVALID) {
                                    "Upstream view is unexpectedly empty: ${view.label}; pixels=$upstreamPixels projectedTriangleAreaPixels=$area"
                                }
                            } else require(upstreamPixels > 10) { "Upstream view is empty: ${view.label}" }
                            frames["upstream-${view.file}"] = upstream
                            if (genericLocalExperiment) {
                                frames["native-local-order-${view.file}"] = GeckoCandidateCaptureDiagnostics.captureLocalGeometry(context, binding, texture, model,
                                    requireNotNull(instances[view.file]), native, mesh, view.file, frames, buffer, identity, { readFrame() })
                            }
                            if (scaleDepthExperiment) {
                                // Exercise native face order, diagonals, UVs and retained local
                                // vertices through the skeletal shader for every ladder pose.
                                val subject = requireNotNull(instances[view.file])
                                val sources = model.geckoFaceNormalSources
                                require(sources.size == 12)
                                val matrices = subject.transform.geckoSequentialMeshPositionMatrices(subject.matrix.unsafe, sources)
                                val nativeModel = binding.model.bake(mapOf(binding.defaultMaterial to texture), SkeletalMesh(context, geckoLocalPositions = true), buildPreview = false)
                                require(nativeModel.geckoFaceNormalSources == sources) { "Local-position mesh source ordering differs" }
                                val nativeMesh = nativeModel.mesh
                                try {
                                    nativeModel.load()
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    drawGeckoLocalPositionMesh(nativeMesh, buffer, matrices, subject.transform.geckoMeshFaceVisibility(sources))
                                    frames["native-local-order-${view.file}"] = readFrame()
                                    if (view.file in setOf("clip-8-sample-3.png", "clip-11-sample-3.png")) {
                                        GeckoCandidateCaptureDiagnostics.captureMagnifiedScale(view.file, native, projection.unsafe, nativeMesh, mesh, buffer, matrices,
                                            subject.transform.geckoMeshFaceVisibility(sources), identity, background, { readFrame() }, frames)
                                    }
                                    if (view.file == "yaw-0.png") {
                                        val parent = subject.transform.children.getValue("root")
                                        val referenceBuilder = SkeletalMesh(context)
                                        for (offset in 24 until rows.size() step 4) {
                                            val positions = FloatArray(12); val uv = FloatArray(8); val first = rows[offset]
                                            for (i in 0..3) {
                                                val row = rows[offset + i]
                                                for (axis in 0..2) positions[i * 3 + axis] = row[axis].floatValue()
                                                uv[i * 2] = texture.transformU(row[3].floatValue()); uv[i * 2 + 1] = texture.transformV(row[4].floatValue())
                                            }
                                            referenceBuilder.addQuad(positions, UnpackedUVArray(uv), 0,
                                                Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue()), texture, "reference-visible-child")
                                        }
                                        val childReference = referenceBuilder.bake(); var childLoaded = false
                                        try {
                                            childReference.load(); childLoaded = true
                                            parent::hidden.forceSet(true)
                                            val visible = subject.transform.geckoMeshFaceVisibility(sources)
                                            require(visible.count { it } == 6)
                                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                            drawGeckoLocalPositionMesh(nativeMesh, buffer, matrices, visible)
                                            val childNative = readFrame(); frames["native-hidden-parent-visible-child.png"] = childNative
                                            identity.pack(buffer.data); buffer.upload(0, 15)
                                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); childReference.draw()
                                            val childUpstream = readFrame(); frames["reference-visible-child.png"] = childUpstream
                                            require((0 until SIZE * SIZE).all { childNative.getRGB(it % SIZE, it / SIZE) == childUpstream.getRGB(it % SIZE, it / SIZE) }) {
                                                "Visible child differs after hiding its parent cube"
                                            }
                                            require((0 until SIZE * SIZE).any { childNative.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) }) {
                                                "Hidden-parent negative control did not change the image"
                                            }
                                            parent::visible.forceSet(false)
                                            require(subject.transform.geckoMeshFaceVisibility(sources).none { it }) { "Invisible parent retained visible descendants" }
                                            GeckoCandidateCaptureDiagnostics.verifyLocalPositionBatches(context, requireNotNull(rawVertices), nativeMesh.buffer.struct.floats, sources.first(), matrices.first(), texture, buffer, background, flippedDiagonal(0), { readFrame() }, frames)
                                        } finally {
                                            parent::hidden.forceSet(false); parent::visible.forceSet(true)
                                            if (childLoaded) childReference.unload() else childReference.drop()
                                        }
                                    }
                                } finally {
                                    nativeModel.retire()
                                    identity.pack(buffer.data); buffer.upload(0, 15)
                                }
                            }
                            if (fireflyGlowModel != null) {
                                // Keep the geometry and texture fixed while disabling
                                // directional shading to isolate color differences.
                                system.reset(faceCulling = false)
                                native.setInt("uSkeletalUnshaded", 1); native.setInt("uPreserveZeroAlpha", 0); native.setFloat("uAlphaCutoff", 0.1f)
                                requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); model.mesh.draw()
                                frames["firefly-unshaded-local-${view.file}"] = readFrame()
                                identity.pack(buffer.data); buffer.upload(0, 15)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw()
                                frames["firefly-unshaded-upstream-${view.file}"] = readFrame()
                                native.setInt("uSkeletalUnshaded", 0)
                                fun drawFireflyLayer(lit: Boolean, reverseWinding: Boolean = false): BufferedImage {
                                    system.reset(faceCulling = false)
                                    glClearColor(0.12f, 0.15f, 0.2f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    requireNotNull(instances[view.file]).transform.pack(buffer.data)
                                    buffer.upload(0, model.transformCount * 16 - 1)
                                    native.setFloat("uAlphaCutoff", 0.1f); model.mesh.draw()
                                    if (lit) {
                                        system.reset(blending = true, faceCulling = true, depthMask = false,
                                            sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                            destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                            sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                            destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                            depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                    } else {
                                        system.reset(faceCulling = false, depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                    }
                                    native.setFloat("uAlphaCutoff", if (lit) 0f else 0.1f)
                                    native.setInt("uPreserveZeroAlpha", if (lit) 1 else 0)
                                    native.setInt("uSkeletalUnshaded", if (lit) 1 else 0)
                                    val originalFrontFace = glGetInteger(GL_FRONT_FACE)
                                    if (reverseWinding) glFrontFace(if (originalFrontFace == GL_CCW) GL_CW else GL_CCW)
                                    try { fireflyGlowModel.mesh.draw() } finally { if (reverseWinding) glFrontFace(originalFrontFace) }
                                    return readFrame()
                                }
                                frames["firefly-unlit-${view.file}"] = drawFireflyLayer(false)
                                frames["firefly-lit-${view.file}"] = drawFireflyLayer(true)
                                frames["firefly-reversed-eyes-${view.file}"] = drawFireflyLayer(true, reverseWinding = true)
                                fun drawFireflyFeature(lit: Boolean): BufferedImage {
                                    system.reset(faceCulling = false)
                                    // Direct controls write native uniforms outside the Shader delegate.
                                    // Reset them before handing ownership back to retained draws.
                                    native.setInt("uSkeletalUnshaded", 0); native.setInt("uPreserveZeroAlpha", 0)
                                    glClearColor(0.12f, 0.15f, 0.2f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                    val subjectModel = requireNotNull(featureModel)
                                    val subject = subjectModel.createInstance(context)
                                    subject.load()
                                    try {
                                        val feature = SkeletalFeature(requireNotNull(featureRenderer), subject)
                                        featureRenderer.entity.data[17] = if (lit) 1 else 0
                                        feature.update(kotlin.time.Duration.ZERO)
                                        subject.transform.reset()
                                        if (view.clip != null) {
                                            subject.neutralAnimation.expressionContext = GeckoLibAnimationState(view.seconds).expressionContext()
                                            subject.neutralAnimation.play(view.clip, restart = true)
                                            subject.neutralAnimation.draw(view.seconds.toDouble().seconds)
                                        }
                                        subject.update(Vec3f(0f, Math.toRadians(view.yaw.toDouble()).toFloat(), 0f))
                                        subject.transform.transform(subject.matrix.unsafe)
                                        feature.drawLayer(EntityLayer.Opaque)
                                        feature.drawLayer(EntityLayer.Translucent)
                                        return readFrame()
                                    } finally { subject.unload() }
                                }
                                frames["firefly-feature-unlit-${view.file}"] = drawFireflyFeature(false)
                                frames["firefly-feature-lit-${view.file}"] = drawFireflyFeature(true)
                                if (view.file == "yaw-0.png") {
                                    fireflyEntityStream = GeckoFireflyEntityStreamProbe.capture(context, requireNotNull(featureModel), requireNotNull(featureRenderer),
                                        buffer, projection.unsafe, units, { readFrame() })
                                    frames.putAll(requireNotNull(fireflyEntityStream).frames)
                                    system.shader.shader = object : Shader(native) {}
                                    native.setMat4f("uViewProjectionMatrix", projection.unsafe)
                                    native.setUniformBuffer("uSkeletalBuffer", buffer)
                                }
                                system.reset(faceCulling = false)
                                native.setInt("uSkeletalUnshaded", 0); native.setInt("uPreserveZeroAlpha", 0); native.setFloat("uAlphaCutoff", 0.1f)
                                identity.pack(buffer.data); buffer.upload(0, 15)
                                glClearColor(0.12f, 0.15f, 0.2f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                mesh.draw()
                                system.reset(blending = true, faceCulling = true, depthMask = false,
                                    sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                requireNotNull(minecraftEyes).draw(rows, projection.unsafe._0.array.copyOf())
                                frames["firefly-minecraft-eyes-${view.file}"] = readFrame()
                                // A depth diagnostic: both passes use the same vertex
                                // program. The base is unshaded and uses a test-only
                                // cutout branch, so it is not a Minecraft base shader.
                                system.reset(faceCulling = false)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                minecraftEyes.draw(rows, projection.unsafe._0.array.copyOf(), baseCutout = true)
                                frames["firefly-same-shader-base-${view.file}"] = readFrame()
                                system.reset(blending = true, faceCulling = true, depthMask = false,
                                    sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                minecraftEyes.draw(rows, projection.unsafe._0.array.copyOf())
                                frames["firefly-same-shader-eyes-${view.file}"] = readFrame()
                                system.reset(faceCulling = false)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw()
                                system.reset(blending = true, faceCulling = false, depthMask = false,
                                    sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                minecraftEyes.draw(rows, projection.unsafe._0.array.copyOf())
                                frames["firefly-minecraft-no-cull-${view.file}"] = readFrame()
                                system.reset(faceCulling = false)
                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw()
                                system.reset(blending = true, faceCulling = true, depthMask = false, depthTest = false,
                                    sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                    destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE)
                                minecraftEyes.draw(rows, projection.unsafe._0.array.copyOf())
                                frames["firefly-minecraft-no-depth-${view.file}"] = readFrame()
                                val eyeBuilder = SkeletalMesh(context)
                                val referenceGlow = requireNotNull(fireflyGlowTexture)
                                for (offset in 0 until rows.size() step 4) {
                                    val positions = FloatArray(12); val uvs = FloatArray(8)
                                    // SkeletalMesh reverses its input order when indexing quads.
                                    // Map the captured emitted order back into that input convention.
                                    for ((index, sourceIndex) in listOf(0, 3, 2, 1).withIndex()) {
                                        val row = rows[offset + sourceIndex]
                                        for (axis in 0..2) positions[index * 3 + axis] = row[axis].floatValue()
                                        uvs[index * 2] = referenceGlow.transformU(row[3].floatValue())
                                        uvs[index * 2 + 1] = referenceGlow.transformV(row[4].floatValue())
                                    }
                                    val first = rows[offset]
                                    eyeBuilder.addQuad(positions, UnpackedUVArray(uvs), 0, Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue()), referenceGlow, "firefly-upstream-eyes")
                                }
                                val referenceGlowMesh = eyeBuilder.bake()
                                try {
                                    referenceGlowMesh.load()
                                    system.reset(faceCulling = false)
                                    native.setInt("uSkeletalUnshaded", 0); native.setInt("uPreserveZeroAlpha", 0); native.setFloat("uAlphaCutoff", 0.1f)
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw()
                                    system.reset(blending = true, faceCulling = true, depthMask = false,
                                        sourceRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        destinationRGB = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        sourceAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        destinationAlpha = de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions.ONE,
                                        depth = de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions.LESS_OR_EQUAL)
                                    native.setInt("uSkeletalUnshaded", 1); native.setInt("uPreserveZeroAlpha", 1); native.setFloat("uAlphaCutoff", 0f)
                                    referenceGlowMesh.draw()
                                    frames["firefly-upstream-native-eyes-${view.file}"] = readFrame()
                                } finally {
                                    if (referenceGlowMesh.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) referenceGlowMesh.unload() else referenceGlowMesh.drop()
                                }
                                system.reset(faceCulling = false); native.setFloat("uAlphaCutoff", 0.1f); native.setInt("uPreserveZeroAlpha", 0); native.setInt("uSkeletalUnshaded", 0)
                            }
                            if (glowTextures != null && glowModels != null) {
                                fun referenceMesh(layerTexture: de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture): de.bixilon.minosoft.gui.rendering.util.mesh.Mesh {
                                    val layerBuilder = SkeletalMesh(context)
                                    for (offset in 0 until rows.size() step 4) {
                                        val positions = FloatArray(12); val uv = FloatArray(8); val first = rows[offset]
                                        for (i in 0..3) {
                                            val row = rows[offset + i]
                                            for (axis in 0..2) positions[i * 3 + axis] = row[axis].floatValue()
                                            uv[i * 2] = layerTexture.transformU(row[3].floatValue()); uv[i * 2 + 1] = layerTexture.transformV(row[4].floatValue())
                                        }
                                        layerBuilder.addQuad(positions, UnpackedUVArray(uv), 0, Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue()), layerTexture, "gecko-glow-reference")
                                    }
                                    return layerBuilder.bake()
                                }
                                val referenceBase = referenceMesh(glowTextures[2]); val referenceGlow = referenceMesh(glowTextures[3])
                                val referenceMeshes = listOf(referenceBase, referenceGlow)
                                try {
                                    referenceMeshes.forEach { it.load() }
                                    fun drawComposite(baseMesh: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh, glowMesh: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh, local: Boolean): BufferedImage {
                                        system.reset(faceCulling = false)
                                        glClearColor(0.12f, 0.15f, 0.2f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                                        if (local) requireNotNull(instances[view.file]).transform.pack(buffer.data) else identity.pack(buffer.data)
                                        buffer.upload(0, if (local) model.transformCount * 16 - 1 else 15)
                                        native.setFloat("uAlphaCutoff", 0.1f); baseMesh.draw()
                                        if (local) frames["glow-base-only-${view.file}"] = readFrame()
                                        de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.GeckoAutoGlowRenderState.apply(system)
                                        native.setFloat("uAlphaCutoff", 0f); glowMesh.draw()
                                        return readFrame()
                                    }
                                    frames["glow-native-${view.file}"] = drawComposite(glowModels[0].mesh, glowModels[1].mesh, true)
                                    frames["glow-upstream-${view.file}"] = drawComposite(referenceBase, referenceGlow, false)
                                } finally {
                                    system.reset(faceCulling = false); native.setFloat("uAlphaCutoff", 0.1f)
                                    referenceMeshes.forEach { if (it.state == de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates.LOADED) it.unload() else it.drop() }
                                }
                            }
                            if (view.file == probeView && rawVertices != null) {
                                val offsets = localOffsets.getValue(view.file).chunked(4)
                                val assignments = faceAssignments.getValue(view.file)
                                // Keep upstream vertices and normals but submit quads in native order.
                                val orderedBuilder = SkeletalMesh(context)
                                for (referenceIndex in assignments) {
                                    val first = rows[referenceIndex * 4]
                                    val positions = FloatArray(12); val uv = FloatArray(8)
                                    for (i in 0..3) {
                                        val row = rows[referenceIndex * 4 + i]
                                        for (axis in 0..2) positions[i * 3 + axis] = row[axis].floatValue()
                                        uv[i * 2] = texture.transformU(row[3].floatValue()); uv[i * 2 + 1] = texture.transformV(row[4].floatValue())
                                    }
                                    orderedBuilder.addQuad(positions, UnpackedUVArray(uv), 0, Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue()), texture, "reference-native-order")
                                }
                                val orderedMesh = orderedBuilder.bake(); var orderedLoaded = false
                                try {
                                    orderedMesh.load(); orderedLoaded = true
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); orderedMesh.draw()
                                    val ordered = readFrame()
                                    frames["reference-native-order.png"] = ordered
                                    reorderedReferenceVsNative = (0 until SIZE * SIZE).count { ordered.getRGB(it % SIZE, it / SIZE) != frame.getRGB(it % SIZE, it / SIZE) }
                                    reorderedReferenceVsUpstream = (0 until SIZE * SIZE).count { ordered.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) }
                                } finally { if (orderedLoaded) orderedMesh.unload() else orderedMesh.drop() }
                                for ((localIndex, referenceIndex) in assignments.withIndex()) {
                                    val compositeDifferences = if (scaleDepthExperiment) (0 until SIZE * SIZE).filter { frame.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) } else emptyList()
                                    require(compositeDifferences.size <= 8192) { "Too many composite pixels for bounded depth probe" }
                                    fun depthsAtDifferences(): List<Float> {
                                        val depthPixels = BufferUtils.createFloatBuffer(SIZE * SIZE)
                                        glReadPixels(fullViewport?.cropX ?: 0, fullViewport?.cropY ?: 0, SIZE, SIZE, GL_DEPTH_COMPONENT, GL_FLOAT, depthPixels)
                                        return compositeDifferences.map { pixel -> depthPixels.get((SIZE - 1 - pixel / SIZE) * SIZE + pixel % SIZE).also { require(it.isFinite()) } }
                                    }
                                    val localOffset = offsets[localIndex]
                                    val packed = rawVertices[localOffset.first() + 5].toRawBits()
                                    val transformId = (packed ushr 12) and 0x7f
                                    val flatMask = (packed ushr 27) and 7
                                    val localPositions = FloatArray(12); val localUv = FloatArray(8)
                                    for (i in 0..3) {
                                        val at = localOffset[i]
                                        for (axis in 0..2) localPositions[i * 3 + axis] = rawVertices[at + axis]
                                        localUv[i * 2] = rawVertices[at + 3]; localUv[i * 2 + 1] = rawVertices[at + 4]
                                    }
                                    val first = localOffset.first()
                                    val localNormal = Vec3f(rawVertices[first + 13], rawVertices[first + 14], rawVertices[first + 15])
                                    val localBuilder = SkeletalMesh(context)
                                    val actualFlip = flippedDiagonal(first)
                                    localBuilder.addQuadWithNormalMaskAndDiagonal(localPositions, UnpackedUVArray(localUv), transformId, localNormal, texture, "native-isolated-quad", flatMask, actualFlip)
                                    val referenceBuilder = SkeletalMesh(context)
                                    val referencePosition = FloatArray(12); val referenceUv = FloatArray(8)
                                    for (i in 0..3) {
                                        val row = rows[referenceIndex * 4 + i]
                                        for (axis in 0..2) referencePosition[i * 3 + axis] = row[axis].floatValue()
                                        referenceUv[i * 2] = texture.transformU(row[3].floatValue()); referenceUv[i * 2 + 1] = texture.transformV(row[4].floatValue())
                                    }
                                    val refFirst = rows[referenceIndex * 4]
                                    referenceBuilder.addQuad(referencePosition, UnpackedUVArray(referenceUv), 0, Vec3f(refFirst[5].floatValue(), refFirst[6].floatValue(), refFirst[7].floatValue()), texture, "upstream-isolated-quad")
                                    val nativeFace = localBuilder.bake(); val referenceFace = referenceBuilder.bake()
                                    var nativeLoaded = false; var referenceLoaded = false
                                    try {
                                        nativeFace.load(); nativeLoaded = true; referenceFace.load(); referenceLoaded = true
                                        requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); nativeFace.draw(); val nativeImage = readFrame()
                                        val nativeDepths = if (scaleDepthExperiment) depthsAtDifferences() else emptyList()
                                        identity.pack(buffer.data); buffer.upload(0, 15)
                                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); referenceFace.draw(); val referenceImage = readFrame()
                                        if (scaleDepthExperiment) {
                                            val referenceDepths = depthsAtDifferences()
                                            compositeDifferences.forEachIndexed { index, pixel -> faceDepthProbes += GeckoCaptureFaceDepthProbe(localIndex, pixel % SIZE, pixel / SIZE, nativeDepths[index], referenceDepths[index], nativeImage.getRGB(pixel % SIZE, pixel / SIZE), referenceImage.getRGB(pixel % SIZE, pixel / SIZE)) }
                                        }
                                        val count = (0 until SIZE * SIZE).count { nativeImage.getRGB(it % SIZE, it / SIZE) != referenceImage.getRGB(it % SIZE, it / SIZE) }
                                        if (count > 0 || scaleDepthExperiment || waveUvProbe && referenceIndex == 1) {
                                            faceDifferences[localIndex] = Triple(referenceIndex, transformId, count)
                                            frames["isolated-native-$localIndex.png"] = nativeImage
                                            frames["isolated-upstream-$localIndex.png"] = referenceImage
                                            val rotatedBuilder = SkeletalMesh(context)
                                            rotatedBuilder.addQuadWithNormalMaskAndDiagonal(localPositions, UnpackedUVArray(localUv), transformId, localNormal, texture, "native-alternate-diagonal", flatMask, !actualFlip)
                                            val rotatedFace = rotatedBuilder.bake(); var rotatedLoaded = false
                                            try {
                                                rotatedFace.load(); rotatedLoaded = true
                                                requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1)
                                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); rotatedFace.draw(); val rotatedImage = readFrame()
                                                flippedFaceDifferences[localIndex] = (0 until SIZE * SIZE).count { rotatedImage.getRGB(it % SIZE, it / SIZE) != referenceImage.getRGB(it % SIZE, it / SIZE) }
                                                frames["isolated-alternate-diagonal-$localIndex.png"] = rotatedImage
                                            } finally { if (rotatedLoaded) rotatedFace.unload() else rotatedFace.drop() }
                                            require(count <= 8192) { "Too many isolated differences for bounded GPU probes" }
                                            val coordinates = if (waveUvProbe && referenceIndex == 1) listOf(95, 94, 96).map { 187 * SIZE + it } else (0 until SIZE * SIZE).asSequence().filter { nativeImage.getRGB(it % SIZE, it / SIZE) != referenceImage.getRGB(it % SIZE, it / SIZE) }.take(64).toList()
                                            val probeFragment = """#version 330 core
                                                out vec4 foutColor;
                                                #include "minosoft:animation"
                                                void main() {
                                                    vec4 sampled = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
                                                    foutColor = vec4(finTextureUV, sampled.a, 1.0);
                                                }
                                            """.trimIndent()
                                            val probe = system.shader.createGraphics(vertex = source(vertex), tessellationControl = null, tessellationEvaluation = null, geometry = null,
                                                fragment = NativeShaderSource(ResourceLocation("acceptance", "probe.fsh"), probeFragment), patchVertices = null)
                                            probe.defines["TRANSFORMS"] = 64
                                            val previousFramebuffer = glGetInteger(GL_FRAMEBUFFER_BINDING)
                                            val previousTexture2d = glGetInteger(GL_TEXTURE_BINDING_2D)
                                            val previousRenderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING)
                                            val framebuffer = glGenFramebuffers(); val color = glGenTextures(); val depth = glGenRenderbuffers()
                                            var probeLoaded = false
                                            try {
                                                glBindTexture(GL_TEXTURE_2D, color)
                                                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, fullViewport?.width ?: SIZE, fullViewport?.height ?: SIZE, 0, GL_RGBA, GL_FLOAT, null as java.nio.ByteBuffer?)
                                                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
                                                glBindRenderbuffer(GL_RENDERBUFFER, depth); glRenderbufferStorage(GL_RENDERBUFFER, if (fullViewport != null) GL_DEPTH_COMPONENT32F else GL_DEPTH_COMPONENT24, fullViewport?.width ?: SIZE, fullViewport?.height ?: SIZE)
                                                glBindFramebuffer(GL_FRAMEBUFFER, framebuffer)
                                                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0)
                                                glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth)
                                                check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "Incomplete floating-point probe framebuffer" }
                                                probe.load(); probeLoaded = true
                                                system.shader.shader = object : Shader(probe) {}
                                                probe.setUniformBuffer("uSkeletalBuffer", buffer); probe.setMat4f("uViewProjectionMatrix", projection.unsafe)
                                                for (i in 0 until 16) if (probe.hasUniform("uTextures[$i]")) probe.setInt("uTextures[$i]", if (i in units) i else fallback)
                                                fun sample(mesh: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh, local: Boolean): List<FloatArray> {
                                                    if (local) { requireNotNull(instances[view.file]).transform.pack(buffer.data); buffer.upload(0, model.transformCount * 16 - 1) }
                                                    else { identity.pack(buffer.data); buffer.upload(0, 15) }
                                                    glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); mesh.draw(); glFinish()
                                                    return coordinates.map { coordinate ->
                                                        val values = BufferUtils.createFloatBuffer(4)
                                                        glReadPixels((fullViewport?.cropX ?: 0) + coordinate % SIZE, (fullViewport?.cropY ?: 0) + SIZE - 1 - coordinate / SIZE, 1, 1, GL_RGBA, GL_FLOAT, values)
                                                        FloatArray(4) { values.get(it) }.also { require(it.all(Float::isFinite)) }
                                                    }
                                                }
                                                val localSamples = sample(nativeFace, true); val referenceSamples = sample(referenceFace, false)
                                                coordinates.forEachIndexed { index, coordinate -> sampleProbes += GeckoCaptureSampleProbe(localIndex, coordinate % SIZE, coordinate / SIZE, localSamples[index], referenceSamples[index]) }
                                            } finally {
                                                glBindFramebuffer(GL_FRAMEBUFFER, previousFramebuffer); glBindRenderbuffer(GL_RENDERBUFFER, previousRenderbuffer); glBindTexture(GL_TEXTURE_2D, previousTexture2d)
                                                system.shader.shader = object : Shader(native) {}
                                                if (probeLoaded) probe.unload()
                                                glDeleteRenderbuffers(depth); glDeleteTextures(color); glDeleteFramebuffers(framebuffer)
                                                glClearColor(0.12f, 0.15f, 0.2f, 1f)
                                            }
                                            requireNotNull(instances[view.file]).transform.pack(buffer.data)
                                            val transformMatrix = FloatArray(16) { buffer.data.get(transformId * 16 + it) }
                                            val gpuVertices = GeckoVertexPrecisionProbe.capture(localPositions, transformMatrix, projection.unsafe._0.array.copyOf())
                                            val localVertices = localUvs.getValue(view.file).subList(localIndex * 4, localIndex * 4 + 4)
                                            for (i in 0..3) {
                                                val (point, uv) = localVertices[i]
                                                val matchingIndex = (0..3).filter { candidate ->
                                                    val row = rows[referenceIndex * 4 + candidate]
                                                    kotlin.math.abs(uv.first - texture.transformU(row[3].floatValue())) <= 0.000001f &&
                                                        kotlin.math.abs(uv.second - texture.transformV(row[4].floatValue())) <= 0.000001f
                                                }.minBy { candidate ->
                                                    val row = rows[referenceIndex * 4 + candidate]
                                                    val dx = point.x - row[0].floatValue(); val dy = point.y - row[1].floatValue(); val dz = point.z - row[2].floatValue()
                                                    dx * dx + dy * dy + dz * dz
                                                }
                                                val matching = rows[referenceIndex * 4 + matchingIndex]
                                                val upstreamPosition = FloatArray(3) { matching[it].floatValue() }
                                                vertexProbes += GeckoCaptureVertexProbe(localIndex, i, matchingIndex, point, upstreamPosition, gpuVertices[i], localPositions.copyOfRange(i * 3, i * 3 + 3), transformMatrix)
                                            }
                                        }
                                    } finally {
                                        if (nativeLoaded) nativeFace.unload() else nativeFace.drop()
                                        if (referenceLoaded) referenceFace.unload() else referenceFace.drop()
                                    }
                                }
                            }
                            if (view.file in localPoints) {
                                val debugBuilder = SkeletalMesh(context)
                                for (offset in 0 until rows.size() step 4) {
                                    val positions = FloatArray(12); val uvs = FloatArray(8)
                                    val first = rows[offset]
                                    val normal = Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue())
                                    for (i in 0..3) {
                                        val row = rows[offset + i]
                                        val point = localPoints.getValue(view.file).minBy { p ->
                                            val dx = p.x - row[0].floatValue(); val dy = p.y - row[1].floatValue(); val dz = p.z - row[2].floatValue()
                                            dx * dx + dy * dy + dz * dz
                                        }
                                        val dx = point.x - row[0].floatValue(); val dy = point.y - row[1].floatValue(); val dz = point.z - row[2].floatValue()
                                        require(dx * dx + dy * dy + dz * dz < 0.00000001f) { "No matching local vertex in ${view.file}" }
                                        positions[i * 3] = point.x; positions[i * 3 + 1] = point.y; positions[i * 3 + 2] = point.z
                                        uvs[i * 2] = texture.transformU(row[3].floatValue()); uvs[i * 2 + 1] = texture.transformV(row[4].floatValue())
                                    }
                                    debugBuilder.addQuad(positions, UnpackedUVArray(uvs), 0, normal, texture, "diagnostic-cpu-positions")
                                }
                                val debugMesh = debugBuilder.bake(); var debugLoaded = false
                                try {
                                    debugMesh.load(); debugLoaded = true
                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); debugMesh.draw()
                                    val cpu = readFrame()
                                    frames["cpu-local-${view.file}"] = cpu
                                } finally { if (debugLoaded) debugMesh.unload() else debugMesh.drop() }
                                if (scaleDepthExperiment && view.file == probeView) {
                                    if (quadStageBytes != null) {
                                        val stage = Jackson.MAPPER.readTree(quadStageBytes)
                                        val combinedBuilder = SkeletalMesh(context)
                                        for ((faceIndex, face) in stage["faces"].withIndex()) {
                                            require(face["referenceQuad"].asInt() == faceIndex && face["matrixColumnMajor"].size() == 16 && face["localVertices"].size() == 4)
                                            for (i in 0 until 16) {
                                                val value = face["matrixColumnMajor"][i]
                                                require(value.isNumber && value.floatValue().isFinite())
                                                buffer.data.put(faceIndex * 16 + i, value.floatValue())
                                            }
                                            val positions = FloatArray(12); val uv = FloatArray(8)
                                            for (i in 0..3) {
                                                val vertex = face["localVertices"][i]
                                                require(vertex.size() == 5 && vertex.all { it.isNumber && it.floatValue().isFinite() })
                                                require((3..4).all { kotlin.math.abs(vertex[it].floatValue() - rows[faceIndex * 4 + i][it].floatValue()) < 0.000001f })
                                                for (axis in 0..2) positions[i * 3 + axis] = vertex[axis].floatValue()
                                                uv[i * 2] = texture.transformU(vertex[3].floatValue()); uv[i * 2 + 1] = texture.transformV(vertex[4].floatValue())
                                            }
                                            val first = rows[faceIndex * 4]
                                            combinedBuilder.addQuad(positions, UnpackedUVArray(uv), faceIndex,
                                                Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue()), texture, "diagnostic-reference-matrix")
                                        }
                                        buffer.upload(0, 12 * 16 - 1)
                                        val combinedMesh = combinedBuilder.bake(); var combinedLoaded = false
                                        try {
                                            combinedMesh.load(); combinedLoaded = true
                                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); combinedMesh.draw()
                                            frames["reference-quad-matrix.png"] = readFrame()
                                            val nativeMatrices = stage["nativeCombinedCubeControls"]
                                            if (nativeMatrices != null) {
                                                require(nativeMatrices.isArray && nativeMatrices.size() == 2)
                                                for ((cubeIndex, cube) in nativeMatrices.withIndex()) {
                                                    require(cube["firstReferenceQuad"].asInt() == cubeIndex * 6 && cube["quadCount"].asInt() == 6)
                                                    val matrix = cube["matrixColumnMajor"]
                                                    require(matrix?.isArray == true && matrix.size() == 16 && matrix.all { it.isNumber && it.floatValue().isFinite() })
                                                    for (faceIndex in cubeIndex * 6 until cubeIndex * 6 + 6) {
                                                        for (component in 0 until 16) buffer.data.put(faceIndex * 16 + component, matrix[component].floatValue())
                                                    }
                                                }
                                                buffer.upload(0, 12 * 16 - 1)
                                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); combinedMesh.draw()
                                                frames["native-generated-cube-matrices.png"] = readFrame()
                                                val nativeArm = nativeMatrices[1]["matrixColumnMajor"]
                                                val referenceArm = stage["faces"][6]["matrixColumnMajor"]
                                                for ((label, axes) in listOf("x" to listOf(0), "y" to listOf(1), "z" to listOf(2), "xyz" to listOf(0, 1, 2))) {
                                                    for (faceIndex in 6 until 12) for (axis in 0..2) {
                                                        val value = if (axis in axes) referenceArm[12 + axis] else nativeArm[12 + axis]
                                                        buffer.data.put(faceIndex * 16 + 12 + axis, value.floatValue())
                                                    }
                                                    buffer.upload(0, 12 * 16 - 1)
                                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); combinedMesh.draw()
                                                    frames["native-cube-translation-$label.png"] = readFrame()
                                                }
                                                if (nativeMatrices.all { it.has("reassociatedMatrixColumnMajor") }) {
                                                    for ((cubeIndex, cube) in nativeMatrices.withIndex()) {
                                                        val matrix = cube["reassociatedMatrixColumnMajor"]
                                                        require(matrix.isArray && matrix.size() == 16 && matrix.all { it.isNumber && it.floatValue().isFinite() })
                                                        for (faceIndex in cubeIndex * 6 until cubeIndex * 6 + 6) for (component in 0 until 16)
                                                            buffer.data.put(faceIndex * 16 + component, matrix[component].floatValue())
                                                    }
                                                    buffer.upload(0, 12 * 16 - 1)
                                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); combinedMesh.draw()
                                                    frames["native-reassociated-cube-matrices.png"] = readFrame()
                                                }
                                                // Replay the evaluated native tree and native cube definitions,
                                                // using reference local quad vertices only for this control.
                                                val root = requireNotNull(instances[view.file]).transform
                                                val bones = listOf(root.children.getValue("root"), root.children.getValue("root").children.getValue("arm"))
                                                val treeMatrices = root.geckoSequentialPositionMatrices(MMat4f().apply { clearAssign() }.unsafe)
                                                val sourceOwners = faceAssignments.getValue(view.file)
                                                for (cubeIndex in 0..1) {
                                                    val source = model.geckoFaceNormalSources[sourceOwners.indexOf(cubeIndex * 6)].source
                                                    val matrix = geckoSequentialCubePositionMatrix(requireNotNull(treeMatrices[bones[cubeIndex].id]),
                                                        requireNotNull(source.cubePivot), source.nativeCubeRotation)
                                                    for (faceIndex in cubeIndex * 6 until cubeIndex * 6 + 6) for (component in 0 until 16) {
                                                        val faceSource = model.geckoFaceNormalSources[sourceOwners.indexOf(faceIndex)].source
                                                        require(faceSource.cubePivot == source.cubePivot && faceSource.nativeCubeRotation == source.nativeCubeRotation)
                                                        val value = matrix._0.array[component] * if (component / 4 == 0 || component / 4 == 2) -1f else 1f
                                                        require(value == stage["faces"][faceIndex]["matrixColumnMajor"][component].floatValue()) {
                                                            "Evaluated native cube matrix differs at face $faceIndex component $component"
                                                        }
                                                        buffer.data.put(faceIndex * 16 + component, value)
                                                    }
                                                }
                                                buffer.upload(0, 12 * 16 - 1)
                                                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); combinedMesh.draw()
                                                val nativeTreeFrame = readFrame()
                                                val referenceFrame = frames.getValue("reference-quad-matrix.png")
                                                require((0 until SIZE * SIZE).all { nativeTreeFrame.getRGB(it % SIZE, it / SIZE) == referenceFrame.getRGB(it % SIZE, it / SIZE) }) {
                                                    "Evaluated native cube matrices produce a different replay image"
                                                }
                                                frames["native-tree-cube-matrices.png"] = nativeTreeFrame
                                                // Rebuild the replay from unrotated native bake data,
                                                // matching both position and UV to each reference vertex.
                                                val owners = faceAssignments.getValue(view.file)
                                                val offsets = localOffsets.getValue(view.file)
                                                val sourceData = requireNotNull(rawVertices)
                                                val nativeBuilder = SkeletalMesh(context)
                                                for (referenceFace in 0 until 12) {
                                                    val localFace = owners.indexOf(referenceFace)
                                                    require(localFace >= 0)
                                                    val source = model.geckoFaceNormalSources[localFace].source
                                                    require(source.localPositions.size == 4 && source.cubePivot != null)
                                                    val positions = FloatArray(12); val uv = FloatArray(8)
                                                    val used = mutableSetOf<Int>()
                                                    for (vertexIndex in 0..3) {
                                                        val expected = stage["faces"][referenceFace]["localVertices"][vertexIndex]
                                                        val nativeVertex = (0..3).single { candidate ->
                                                            val point = source.localPositions[candidate]
                                                            val offset = offsets[localFace * 4 + candidate]
                                                            candidate !in used && kotlin.math.abs(-point.x - expected[0].floatValue()) < 0.000001f &&
                                                                kotlin.math.abs(point.y - expected[1].floatValue()) < 0.000001f &&
                                                                kotlin.math.abs(-point.z - expected[2].floatValue()) < 0.000001f &&
                                                                kotlin.math.abs(sourceData[offset + 3] - texture.transformU(expected[3].floatValue())) < 0.000001f &&
                                                                kotlin.math.abs(sourceData[offset + 4] - texture.transformV(expected[4].floatValue())) < 0.000001f
                                                        }
                                                        used += nativeVertex
                                                        val point = source.localPositions[nativeVertex]
                                                        val offset = offsets[localFace * 4 + nativeVertex]
                                                        positions[vertexIndex * 3] = -point.x; positions[vertexIndex * 3 + 1] = point.y; positions[vertexIndex * 3 + 2] = -point.z
                                                        uv[vertexIndex * 2] = sourceData[offset + 3]; uv[vertexIndex * 2 + 1] = sourceData[offset + 4]
                                                    }
                                                    val first = rows[referenceFace * 4]
                                                    nativeBuilder.addQuad(positions, UnpackedUVArray(uv), referenceFace,
                                                        Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue()), texture, "diagnostic-native-local")
                                                }
                                                val nativeMesh = nativeBuilder.bake(); var nativeLoaded = false
                                                try {
                                                    nativeMesh.load(); nativeLoaded = true
                                                    glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); nativeMesh.draw()
                                                    val nativeLocalFrame = readFrame()
                                                    require((0 until SIZE * SIZE).all { nativeLocalFrame.getRGB(it % SIZE, it / SIZE) == referenceFrame.getRGB(it % SIZE, it / SIZE) }) {
                                                        "Native local geometry and cube matrices produce a different replay image"
                                                    }
                                                    frames["native-local-tree-cube-matrices.png"] = nativeLocalFrame
                                                } finally { if (nativeLoaded) nativeMesh.unload() else nativeMesh.drop() }
                                            }
                                        } finally { if (combinedLoaded) combinedMesh.unload() else combinedMesh.drop() }
                                    }
                                    // Substitute reference positions for one face at a time while
                                    // retaining the same upstream quad order, UVs and normals.
                                    // This is a diagnostic hybrid, not a production render.
                                    require(rows.size() == 48)
                                    identity.pack(buffer.data); buffer.upload(0, 15)
                                    for (control in 0..12) {
                                        val referenceFaces = if (control == 12) setOf(6, 8) else setOf(control)
                                        val hybridBuilder = SkeletalMesh(context)
                                        for (offset in 0 until rows.size() step 4) {
                                            val positions = FloatArray(12); val uvs = FloatArray(8); val first = rows[offset]
                                            for (i in 0..3) {
                                                val row = rows[offset + i]
                                                val point = localPoints.getValue(view.file).minBy { p ->
                                                    val dx = p.x - row[0].floatValue(); val dy = p.y - row[1].floatValue(); val dz = p.z - row[2].floatValue()
                                                    dx * dx + dy * dy + dz * dz
                                                }
                                                val local = floatArrayOf(point.x, point.y, point.z)
                                                for (axis in 0..2) positions[i * 3 + axis] = if (offset / 4 in referenceFaces) row[axis].floatValue() else local[axis]
                                                uvs[i * 2] = texture.transformU(row[3].floatValue()); uvs[i * 2 + 1] = texture.transformV(row[4].floatValue())
                                            }
                                            hybridBuilder.addQuad(positions, UnpackedUVArray(uvs), 0,
                                                Vec3f(first[5].floatValue(), first[6].floatValue(), first[7].floatValue()), texture, "diagnostic-hybrid-face")
                                        }
                                        val hybrid = hybridBuilder.bake(); var hybridLoaded = false
                                        try {
                                            hybrid.load(); hybridLoaded = true
                                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); hybrid.draw()
                                            val name = if (control == 12) "hybrid-reference-faces-6-8.png" else "hybrid-reference-face-$control.png"
                                            frames[name] = readFrame()
                                        } finally { if (hybridLoaded) hybrid.unload() else hybrid.drop() }
                                    }
                                }
                            }
                        } finally { if (loaded) mesh.unload() else mesh.drop() }
                    }

        evidence.fireflyEntityStream = fireflyEntityStream
        evidence.isolationRasterState = isolationRasterState
        evidence.reorderedReferenceVsNative = reorderedReferenceVsNative
        evidence.reorderedReferenceVsUpstream = reorderedReferenceVsUpstream
        evidence.gpuUniformReadbacks = gpuUniformReadbacks
        evidence.rangedDrawVerified = rangedDrawVerified
        evidence.productionStreamDrawVerified = productionStreamDrawVerified
        evidence.productionStreamPackedNormals = productionStreamPackedNormals
    }
}
