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
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.drawGeckoLocalPositionLitMesh
import de.bixilon.minosoft.gui.rendering.skeletal.instance.drawGeckoLocalPositionMesh
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceMeshNormals
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoSequentialMeshPositionMatrices
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMesh
import de.bixilon.minosoft.gui.rendering.skeletal.shader.LightmapSkeletalShader
import de.bixilon.minosoft.gui.rendering.skeletal.shader.SkeletalShader
import de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShaderSource
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.opengl.buffer.uniform.OpenGlUniformBuffer
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL15.glGetBufferSubData
import org.lwjgl.opengl.GL31.GL_UNIFORM_BUFFER
import java.awt.image.BufferedImage

/** Cohesive GPU diagnostics for local-geometry and magnified-scale captures. */
internal object GeckoCandidateCaptureDiagnostics {
    private const val SIZE = 256

    fun verifyPreviewVertices(
        model: de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel,
        texture: de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture,
        clip: String?, seconds: Float, reference: com.fasterxml.jackson.databind.JsonNode,
    ): Float {
        val player = requireNotNull(model.preview.createPlayer())
        player.select(clip)
        val ticks = kotlin.math.round(seconds * 20f).toInt()
        require(kotlin.math.abs(ticks / 20f - seconds) < .000001f)
        repeat(ticks) { player.tick() }
        val matrices = requireNotNull(player.faceMatrices)
        val actual = model.preview.quads.mapIndexedNotNull { index, face ->
            val matrix = matrices[index] ?: return@mapIndexedNotNull null
            val local = requireNotNull(face.localPositions)
            (0..3).map { vertex ->
                val point = matrix * Vec3f(local[vertex * 3], local[vertex * 3 + 1], local[vertex * 3 + 2])
                point to face.uv.raw[vertex].toRawBits()
            }
        }
        require(actual.size * 4 == reference.size()) { "Preview and reference visible vertex counts differ" }
        val expected = reference.map { row ->
            Vec3f(row[0].floatValue(), row[1].floatValue(), row[2].floatValue()) to
                de.bixilon.minosoft.gui.rendering.util.mesh.uv.PackedUV(texture.transformU(row[3].floatValue()), texture.transformV(row[4].floatValue())).raw.toRawBits()
        }.chunked(4)
        fun distance(a: Vec3f, b: Vec3f) = maxOf(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y), kotlin.math.abs(a.z - b.z))
        fun pairFaces(referenceFaces: List<List<Pair<Vec3f, Int>>>): Float? {
            fun faceError(left: List<Pair<Vec3f, Int>>, right: List<Pair<Vec3f, Int>>): Float? {
                fun pair(vertex: Int, used: Int, error: Float): Float? {
                    if (vertex == 4) return error
                    for (candidate in 0..3) {
                        val delta = distance(left[vertex].first, right[candidate].first)
                        if (used and (1 shl candidate) != 0 || left[vertex].second != right[candidate].second || delta > .000001f) continue
                        pair(vertex + 1, used or (1 shl candidate), maxOf(error, delta))?.let { return it }
                    }
                    return null
                }
                return pair(0, 0, 0f)
            }
            val errors = actual.map { left -> referenceFaces.map { right -> faceError(left, right) } }
            val owners = IntArray(referenceFaces.size) { -1 }
            fun assign(index: Int, seen: BooleanArray): Boolean {
                for (candidate in referenceFaces.indices) {
                    if (seen[candidate] || errors[index][candidate] == null) continue
                    seen[candidate] = true
                    if (owners[candidate] < 0 || assign(owners[candidate], seen)) { owners[candidate] = index; return true }
                }
                return false
            }
            if (!actual.indices.all { assign(it, BooleanArray(referenceFaces.size)) }) return null
            return owners.indices.maxOf { requireNotNull(errors[owners[it]][it]) }
        }
        val result = requireNotNull(pairFaces(expected)) { "Preview faces, vertices or UV associations differ from GeckoLib" }
        if (clip == null && expected.size > 1) {
            var first = 0; var second = 4; var greatest = -1f
            for (a in 0 until expected.size * 4) for (b in 0 until expected.size * 4) if (a / 4 != b / 4) {
                val delta = distance(expected[a / 4][a % 4].first, expected[b / 4][b % 4].first)
                if (delta > greatest) { first = a; second = b; greatest = delta }
            }
            val altered = expected.map { it.toMutableList() }
            val old = altered[first / 4][first % 4]
            altered[first / 4][first % 4] = altered[second / 4][second % 4]
            altered[second / 4][second % 4] = old
            require(pairFaces(altered) == null) { "Cross-face vertex reassignment negative control passed" }
        }
        return result
    }

    fun verifyLocalPositionBatches(
        context: RenderContext, raw: FloatArray, stride: Int,
        first: de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource,
        matrix: de.bixilon.kmath.mat.mat4.f.Mat4f,
        texture: de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture,
        buffer: de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer,
        background: Int, flipped: Boolean, readFrame: () -> BufferedImage, frames: MutableMap<String, BufferedImage>,
    ) {
        // A visible face beyond the first matrix batch must
        // reuse slot zero and retain its original draw range.
        val positions = FloatArray(12) { index -> raw[(index / 3) * stride + index % 3] }
        val uvs = FloatArray(8) { index -> raw[(index / 2) * stride + 3 + index % 2] }
        val bakedNormal = Vec3f(raw[13], raw[14], raw[15])
        fun repeatedFace(count: Int): de.bixilon.minosoft.gui.rendering.util.mesh.Mesh {
            val repeated = SkeletalMesh(context, geckoLocalPositions = true)
            repeat(count) { repeated.addGeckoQuad(positions, UnpackedUVArray(uvs), first.transform, bakedNormal, texture,
                first.path, first.normalMask, flipped, first.source) }
            return repeated.bake()
        }
        val single = repeatedFace(1); val many = repeatedFace(65)
        var singleLoaded = false; var manyLoaded = false
        try {
            single.load(); singleLoaded = true; many.load(); manyLoaded = true
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionMesh(single, buffer, listOf(matrix), booleanArrayOf(true))
            val expected = readFrame()
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionMesh(many, buffer, List(65) { matrix }, BooleanArray(65) { it == 64 })
            val batched = readFrame(); frames["native-local-second-batch.png"] = batched
            require((0 until SIZE * SIZE).all { batched.getRGB(it % SIZE, it / SIZE) == expected.getRGB(it % SIZE, it / SIZE) }) {
                "Second local-position batch differs from the single-face draw"
            }
            require((0 until SIZE * SIZE).any { expected.getRGB(it % SIZE, it / SIZE) != background }) {
                "Second local-position batch control is empty"
            }
            val shifted = MMat4f().apply { set(matrix); translateAssign(Vec3f(.25f, 0f, 0f)) }.unsafe
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionMesh(single, buffer, listOf(matrix), booleanArrayOf(true))
            drawGeckoLocalPositionMesh(single, buffer, listOf(shifted), booleanArrayOf(true))
            val expectedBoth = readFrame()
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionMesh(many, buffer, List(65) { if (it == 64) shifted else matrix }, BooleanArray(65) { it == 0 || it == 64 })
            val both = readFrame(); frames["native-local-two-batches.png"] = both
            require((0 until SIZE * SIZE).all { both.getRGB(it % SIZE, it / SIZE) == expectedBoth.getRGB(it % SIZE, it / SIZE) }) {
                "Visible faces across local-position batches differ from separate draws"
            }
            require((0 until SIZE * SIZE).any { both.getRGB(it % SIZE, it / SIZE) != batched.getRGB(it % SIZE, it / SIZE) }) {
                "Two-batch negative control did not change the image"
            }
        } finally {
            if (singleLoaded) single.unload() else single.drop()
            if (manyLoaded) many.unload() else many.drop()
        }
    }

    fun captureLocalGeometry(
        context: RenderContext, binding: de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinding,
        texture: de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture,
        model: de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel, subject: SkeletalInstance,
        shader: de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader,
        referenceMesh: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh, name: String, frames: MutableMap<String, BufferedImage>,
        buffer: de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer,
        identity: TransformInstance, readFrame: () -> BufferedImage,
    ): BufferedImage {
        val local = binding.model.bake(mapOf(binding.defaultMaterial to texture), SkeletalMesh(context, geckoLocalPositions = true), buildPreview = false)
        try {
            require(local.geckoFaceNormalSources == model.geckoFaceNormalSources && local.geckoFaceNormalSources.isNotEmpty())
            local.load()
            val matrices = subject.transform.geckoSequentialMeshPositionMatrices(subject.matrix.unsafe, local.geckoFaceNormalSources)
            val visible = subject.transform.geckoMeshFaceVisibility(local.geckoFaceNormalSources)
            shader.setInt("uSkeletalUnshaded", 1)
            identity.pack(buffer.data); buffer.upload(0, 15)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); referenceMesh.draw()
            frames["unshaded-upstream-$name"] = readFrame()
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionMesh(local.mesh, buffer, matrices, visible)
            return readFrame()
        } finally {
            local.retire()
            shader.setInt("uSkeletalUnshaded", 0)
            identity.pack(buffer.data); buffer.upload(0, 15)
        }
    }

    fun recordLocalGeometryComparisons(metadata: com.fasterxml.jackson.databind.node.ObjectNode, frames: Map<String, BufferedImage>, names: List<String>) {
        metadata.put("experimentalLocalGeometry", true)
        val comparisons = metadata.putObject("nativeLocalOrderDifferentPixels")
        for (name in names) {
            val local = frames.getValue("native-local-order-$name"); val upstream = frames.getValue("unshaded-upstream-$name")
            comparisons.put(name, (0 until SIZE * SIZE).count { local.getRGB(it % SIZE, it / SIZE) != upstream.getRGB(it % SIZE, it / SIZE) })
        }
    }

    fun recordMagnifiedScaleControls(metadata: com.fasterxml.jackson.databind.node.ObjectNode, frames: Map<String, BufferedImage>) {
        val magnified = metadata.putObject("magnifiedScaleControls")
        for (name in listOf("clip-8-sample-3.png", "clip-11-sample-3.png")) {
            val local = frames.getValue("magnified-native-$name"); val reference = frames.getValue("magnified-reference-$name")
            magnified.putObject(name).apply {
                put("scale", 1000); put("scope", "Magnified native shader replay of captured reference vertices; not a game framebuffer")
                put("nativeForegroundPixels", (0 until SIZE * SIZE).count { local.getRGB(it % SIZE, it / SIZE) != local.getRGB(0, 0) })
                put("referenceForegroundPixels", (0 until SIZE * SIZE).count { reference.getRGB(it % SIZE, it / SIZE) != reference.getRGB(0, 0) })
                put("differentPixels", (0 until SIZE * SIZE).count { local.getRGB(it % SIZE, it / SIZE) != reference.getRGB(it % SIZE, it / SIZE) })
            }
        }
    }

    fun magnifiedScaleCard(name: String, metadata: com.fasterxml.jackson.databind.JsonNode): String {
        if (name !in setOf("clip-8-sample-3.png", "clip-11-sample-3.png")) return ""
        return "<figure><img src=\"magnified-native-$name\" alt=\"Magnified native geometry\"><figcaption>Native, 1000× view</figcaption></figure><figure><img src=\"magnified-reference-$name\" alt=\"Magnified reference geometry\"><figcaption>Reference vertices, 1000× view · ${metadata["magnifiedScaleControls"][name]["differentPixels"].asInt()} pixels differ</figcaption></figure>"
    }

    fun captureMagnifiedScale(
        name: String, shader: de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShader,
        projection: de.bixilon.kmath.mat.mat4.f.Mat4f,
        nativeMesh: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh,
        referenceMesh: de.bixilon.minosoft.gui.rendering.util.mesh.Mesh,
        buffer: de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer,
        matrices: List<de.bixilon.kmath.mat.mat4.f.Mat4f>, visible: BooleanArray, identity: TransformInstance,
        background: Int, readFrame: () -> BufferedImage, frames: MutableMap<String, BufferedImage>,
    ) {
        val factor = 1000f
        val w = projection[3, 1] * .5f + projection[3, 3]
        require(w.isFinite() && w != 0f)
        val centerX = (projection[0, 1] * .5f + projection[0, 3]) / w
        val centerY = (projection[1, 1] * .5f + projection[1, 3]) / w
        val magnified = MMat4f().apply {
            set(projection)
            for (column in 0..3) {
                this[0, column] = factor * projection[0, column] + (1f - factor) * centerX * projection[3, column]
                this[1, column] = factor * projection[1, column] + (1f - factor) * centerY * projection[3, column]
            }
        }
        try {
            shader.setMat4f("uViewProjectionMatrix", magnified.unsafe)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionMesh(nativeMesh, buffer, matrices, visible)
            val local = readFrame()
            identity.pack(buffer.data); buffer.upload(0, 15)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); referenceMesh.draw()
            val reference = readFrame()
            val localPixels = (0 until SIZE * SIZE).count { local.getRGB(it % SIZE, it / SIZE) != background }
            val referencePixels = (0 until SIZE * SIZE).count { reference.getRGB(it % SIZE, it / SIZE) != background }
            if (name == "clip-8-sample-3.png") require(localPixels > 10 && referencePixels > 10) { "Magnified tiny-scale geometry is not visible" }
            else require(localPixels == 0 && referencePixels == 0) { "Collapsed zero-scale geometry became visible" }
            frames["magnified-native-$name"] = local; frames["magnified-reference-$name"] = reference
        } finally { shader.setMat4f("uViewProjectionMatrix", projection) }
    }

    fun verifyLocalLitBatch(
        context: RenderContext,
        buffer: de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer,
        faceBuffer: de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer,
        streamShader: de.bixilon.minosoft.gui.rendering.skeletal.shader.LightmapSkeletalShader,
        current: SkeletalInstance,
        model: de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel,
        firstSource: de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource,
        positions: FloatArray, uvs: FloatArray, bakedNormal: Vec3f,
        texture: de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture,
        readFrame: () -> BufferedImage, frames: MutableMap<String, BufferedImage>,
    ) {
        val localBuilder = SkeletalMesh(context, geckoLocalPositions = true)
        repeat(65) {
            localBuilder.addGeckoQuad(positions, UnpackedUVArray(uvs), firstSource.transform, bakedNormal, texture,
                firstSource.path, firstSource.normalMask, false, firstSource.source)
        }
        val localMesh = localBuilder.bake(); var localLoaded = false
        try {
            localMesh.load(); localLoaded = true
            val cubeMatrix = current.transform.geckoSequentialMeshPositionMatrices(current.matrix.unsafe, model.geckoFaceNormalSources).first()
            val matrices = List(65) { cubeMatrix }
            val visible = BooleanArray(65) { it == 64 }
            val normals = List(65) { floatArrayOf(0f, 1f, 0f) }
            streamShader.geckoBlockLighting = true
            streamShader.geckoViewMatrix = context.camera.matrix.viewMatrix
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionLitMesh(localMesh, buffer, matrices, visible, normals, faceBuffer, streamShader)
            val positive = readFrame()
            require(streamShader.geckoFaceNormalBase == 64 && !streamShader.geckoUseFaceNormals)
            (faceBuffer as de.bixilon.minosoft.gui.rendering.system.opengl.buffer.uniform.OpenGlUniformBuffer).bind(); val upload = BufferUtils.createFloatBuffer(4); glGetBufferSubData(GL_UNIFORM_BUFFER, 0L, upload)
            require(upload.get(0) == 0f && upload.get(1) == 1f && upload.get(2) == 0f)
            normals[64][1] = -1f
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            drawGeckoLocalPositionLitMesh(localMesh, buffer, matrices, visible, normals, faceBuffer, streamShader)
            val negative = readFrame()
            require((0 until 256 * 256).any { positive.getRGB(it % 256, it / 256) != negative.getRGB(it % 256, it / 256) }) {
                "Second-batch normal stream did not change the local-position draw"
            }
            frames["native-local-stream-positive.png"] = positive
            frames["native-local-stream-negative.png"] = negative
            val subject = SkeletalInstance(context, model, current.transform)
            subject.matrix.set(current.matrix.unsafe); subject.load()
            try {
                val sources = localBuilder.geckoFaceNormalSources.toList()
                val actualMatrices = subject.transform.geckoSequentialMeshPositionMatrices(subject.matrix.unsafe, sources)
                val actualNormals = subject.transform.geckoReferenceMeshNormals(
                    geckoReferenceInitialNormal(context.camera.matrix.viewMatrix, subject.matrix.unsafe), sources)
                val actualVisible = subject.transform.geckoMeshFaceVisibility(sources)
                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                drawGeckoLocalPositionLitMesh(localMesh, buffer, actualMatrices, actualVisible, actualNormals, faceBuffer, streamShader)
                val expectedDraw = readFrame()
                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                subject.drawGeckoLocalBlockMesh(streamShader, localMesh, sources)
                val actualDraw = readFrame()
                require((0 until 256 * 256).all { actualDraw.getRGB(it % 256, it / 256) == expectedDraw.getRGB(it % 256, it / 256) }) {
                    "Skeletal instance local-position draw differs from the direct control"
                }
                require(streamShader.geckoFaceNormalBase == 64 && !streamShader.geckoUseFaceNormals)
                frames["skeletal-instance-local-block.png"] = actualDraw
                val bakedBuilder = SkeletalMesh(context)
                repeat(65) {
                    bakedBuilder.addGeckoQuad(positions, UnpackedUVArray(uvs), firstSource.transform, bakedNormal, texture,
                        firstSource.path, firstSource.normalMask, false, firstSource.source)
                }
                val bakedMesh = bakedBuilder.bake(); var bakedLoaded = false
                try {
                    bakedMesh.load(); bakedLoaded = true
                    val pairedModel = model.copy(mesh = bakedMesh, geckoLocalPositionMesh = localMesh, geckoFaceNormalSources = sources)
                    val paired = SkeletalInstance(context, pairedModel, current.transform)
                    paired.matrix.set(current.matrix.unsafe); paired.load()
                    try {
                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                        paired.drawMesh(streamShader, bakedMesh, paired.alphaCutoff, geckoBlockLighting = true)
                        val routed = readFrame()
                        require((0 until 256 * 256).all { routed.getRGB(it % 256, it / 256) == expectedDraw.getRGB(it % 256, it / 256) }) {
                            "Automatic paired-mesh draw differs from the local-position control"
                        }
                        require(streamShader.geckoFaceNormalBase == 64 && !streamShader.geckoUseFaceNormals)
                        frames["skeletal-automatic-local-block.png"] = routed
                        val vertex = NativeShaderSource(ResourceLocation("acceptance", "entity-stream.vsh"), """#version 330 core
layout (location = 0) in vec3 vinPosition;
layout (location = 2) in float vinTransformNormal;
out vec3 finFragmentPosition;
#define MINOSOFT_SKELETAL_FULL_NORMAL
#include "minosoft:skeletal/vertex"
void main() { run_skeletal(floatBitsToUint(vinTransformNormal), vinPosition); }
""".trimIndent())
                        val fragment = NativeShaderSource(ResourceLocation("acceptance", "entity-stream.fsh"), """#version 330 core
in vec4 finTintColor;
out vec4 outputColor;
void main() { outputColor = finTintColor; }
""".trimIndent())
                        val native = context.system.shader.createGraphics(vertex = vertex, tessellationControl = null, tessellationEvaluation = null,
                            geometry = null, fragment = fragment, patchVertices = null)
                        val tinted = SkeletalShader(native, buffer, faceBuffer)
                        tinted.load()
                        try {
                            tinted.viewProjectionMatrix = streamShader.viewProjectionMatrix
                            val priorDraws = paired.geckoLocalPositionDraws
                            val priorFallbacks = paired.geckoLocalPositionFallbacks
                            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                            paired.drawMesh(tinted, bakedMesh, paired.alphaCutoff, geckoBlockLighting = true)
                            val entityRouted = readFrame()
                            require(paired.geckoLocalPositionDraws == priorDraws + 1 && paired.geckoLocalPositionFallbacks == priorFallbacks)
                            require((0 until 256 * 256).all { entityRouted.getRGB(it % 256, it / 256) == expectedDraw.getRGB(it % 256, it / 256) }) {
                                "Tinted entity local-position draw differs from the local-position control"
                            }
                            require(tinted.geckoFaceNormalBase == 64 && !tinted.geckoUseFaceNormals)
                            frames["skeletal-automatic-local-entity.png"] = entityRouted
                        } finally { tinted.unload() }
                        streamShader.use()
                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                        paired.drawMesh(streamShader, bakedMesh, paired.alphaCutoff, unshaded = true, geckoBlockLighting = true)
                        val routedUnshaded = readFrame()
                        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                        drawGeckoLocalPositionMesh(localMesh, buffer, actualMatrices, actualVisible)
                        val directUnshaded = readFrame()
                        require((0 until 256 * 256).all { routedUnshaded.getRGB(it % 256, it / 256) == directUnshaded.getRGB(it % 256, it / 256) }) {
                            "Automatic unshaded paired-mesh draw differs from the local-position control"
                        }
                        frames["skeletal-automatic-local-unshaded.png"] = routedUnshaded
                    } finally { paired.unload() }
                } finally { if (bakedLoaded) bakedMesh.unload() else bakedMesh.drop() }
            } finally { subject.unload() }
        } finally { if (localLoaded) localMesh.unload() else localMesh.drop() }
    }

}
