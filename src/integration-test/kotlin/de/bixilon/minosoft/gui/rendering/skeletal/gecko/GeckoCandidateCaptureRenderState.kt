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

internal data class GeckoCaptureFaceDepthProbe(val quad: Int, val x: Int, val y: Int, val nativeDepth: Float, val referenceDepth: Float, val nativeColor: Int, val referenceColor: Int)
internal data class GeckoCaptureVertexProbe(val quad: Int, val vertex: Int, val upstreamVertex: Int, val cpu: Vec3f, val upstream: FloatArray, val gpu: FloatArray, val input: FloatArray, val transform: FloatArray)
internal data class GeckoCaptureGuiVertexProbe(val referenceQuad: Int, val referenceVertex: Int, val values: FloatArray, val nativeClip: FloatArray)
internal data class GeckoCaptureScaleLightSample(val view: String, val nativeQuad: Int, val referenceQuad: Int, val packed: IntArray, val historyPacked: IntArray, val gameShade: Float, val nativeShade: Float)

internal data class GeckoCandidateCaptureRenderEnvironment(
    val context: RenderContext,
    val system: OpenGlRenderSystem,
    val binding: SkeletalModelBinding,
    val model: BakedSkeletalModel,
    val texture: ShaderTexture,
    val native: NativeShader,
    val buffer: FloatUniformBuffer,
    val featureModel: BakedSkeletalModel?,
    val featureRenderer: EntityRenderer<Pig>?,
    val layerControlResource: ResourceLocation,
    val layerControlTexture: ShaderTexture?,
    val layerControlModel: BakedSkeletalModel?,
    val mirrorModel: BakedSkeletalModel?,
    val fireflyGlowBytes: ByteArray?,
    val glowMaskBytes: ByteArray?,
    val fireflyGlowTexture: ShaderTexture?,
    val fireflyGlowModel: BakedSkeletalModel?,
    val glowModels: List<BakedSkeletalModel>?,
    val glowTextures: List<ShaderTexture>?,
    val units: Set<Int>,
    val fallback: Int,
    val minecraftEyes: MinecraftEyesReference?,
    val normalProbe: GeckoNormalPrecisionProbe?,
    val packedLightProbe: GeckoPackedLightProbe?,
)

internal data class GeckoCandidateCaptureRenderSettings(
    val views: List<GeckoCaptureView>,
    val diagnosticReference: Boolean,
    val rawVertices: FloatArray?,
    val reference: JsonNode?,
    val scaleGeometryOnly: Boolean,
    val previewReferenceCheck: Boolean,
    val experimentalGameDepth: Boolean,
    val experimentalGuiScale: Float,
    val experimentalGuiModelScale: Float?,
    val experimentalGuiUlpBias: Int,
    val fullViewport: GeckoViewportControl?,
    val waveUvProbe: Boolean,
    val probeView: String,
    val partialScaleReference: Boolean,
    val scaleDepthExperiment: Boolean,
    val genericLocalExperiment: Boolean,
    val scaleViewport: GeckoViewportControl?,
    val quadStageBytes: ByteArray?,
    val scalePackedNormals: JsonNode?,
    val excludedScaleFrames: List<String>,
    val isolationFramebuffer: Int,
    val scaleFramebuffer: Int,
    val scaleViewportFramebuffer: Int,
)

internal data class GeckoCandidateCaptureRenderCallbacks(
    val sampleIsolationDepth: (String) -> Unit,
    val flippedDiagonal: (Int) -> Boolean,
    val source: (String) -> NativeShaderSource,
    val bounded: (Path) -> ByteArray,
    val readFrame: (Int, Int) -> BufferedImage,
)

internal class GeckoCandidateCaptureRenderEvidence {
    val frames = linkedMapOf<String, BufferedImage>()
    var ladderCameraBytes: ByteArray? = null
    var scale: Float = 0f
    var fireflyEntityStream: GeckoFireflyEntityStreamProbe.Result? = null
    val bounds = linkedMapOf<String, List<Float>>()
    var isolationRasterState: com.fasterxml.jackson.databind.node.ObjectNode? = null
    val collapsedGeometry = mutableSetOf<String>()
    val projectedAreas = mutableMapOf<String, Double>()
    val smallProjectedFrames = mutableSetOf<String>()
    val emptyCollapsedFrames = mutableSetOf<String>()
    val instances = linkedMapOf<String, SkeletalInstance>()
    val facingControls = linkedMapOf<String, SkeletalInstance>()
    val localPoints = linkedMapOf<String, List<Vec3f>>()
    val localUvs = linkedMapOf<String, List<Pair<Vec3f, Pair<Float, Float>>>>()
    val localOffsets = linkedMapOf<String, List<Int>>()
    val faceAssignments = linkedMapOf<String, IntArray>()
    val faceAmbiguities = linkedMapOf<String, Int>()
    val faceDifferences = linkedMapOf<Int, Triple<Int, Int, Int>>()
    var reorderedReferenceVsNative: Int? = null
    var reorderedReferenceVsUpstream: Int? = null
    val flippedFaceDifferences = linkedMapOf<Int, Int>()
    val sampleProbes = mutableListOf<GeckoCaptureSampleProbe>()
    val faceDepthProbes = mutableListOf<GeckoCaptureFaceDepthProbe>()
    val vertexProbes = mutableListOf<GeckoCaptureVertexProbe>()
    val guiVertexProbes = mutableListOf<GeckoCaptureGuiVertexProbe>()
    val uvErrors = linkedMapOf<String, Float>()
    val previewVertexErrors = linkedMapOf<String, Float>()
    val matchedQuads = linkedMapOf<String, Int>()
    val diagonalDifferences = linkedMapOf<String, Int>()
    val transformNames = linkedMapOf<Int, String>()
    val normalProbeSamples = mutableListOf<GeckoCaptureNormalProbeSample>()
    val scaleLightSamples = mutableListOf<GeckoCaptureScaleLightSample>()
    var gpuUniformReadbacks = 0
    var rangedDrawVerified = false
    var productionStreamDrawVerified = false
    var productionStreamPackedNormals: List<List<Int>> = emptyList()
}
