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

import de.bixilon.minosoft.test.ITUtil.skipWithout
import de.bixilon.minosoft.util.json.Jackson
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoNormalMatrix
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceNormalAxes
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoNormalScaleFactors
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceCubeNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.packGeckoFaceNormal
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.system.MemoryUtil.NULL
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.math.abs

/** Diagnostic replay of model-derived cube matrices, not production shader parity. */
class GeckoScaleNormalHistoryGpuTest {
    @Test
    fun replayLayeredScaleNormals() {
        skipWithout("gecko.scaleNormalReference")
        val referencePath = Path.of(requireNotNull(System.getProperty("gecko.scaleNormalReference")))
        val stagePath = Path.of(requireNotNull(System.getProperty("gecko.scaleNormalStages")))
        val lightPath = Path.of(requireNotNull(System.getProperty("gecko.scaleNormalLight")))
        val output = Path.of(requireNotNull(System.getProperty("gecko.scaleNormalOutput")))
        val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
        fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val refBytes = Files.readAllBytes(referencePath); val stageBytes = Files.readAllBytes(stagePath); val light = Files.readAllBytes(lightPath)
        val reference = Jackson.MAPPER.readTree(refBytes); val stages = Jackson.MAPPER.readTree(stageBytes)
        require(stages["referenceSha256"].asText() == digest(refBytes))
        require(digest(light) == "de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d")
        val frames = reference["frames"]; val packed = reference["packedNormals"]
        val capturedRows = stages["cubes"].associateBy { it["view"].asText() to it["cube"].asInt() }
        val rows = stages["nativeCubes"].associateBy { it["view"].asText() to it["cube"].asInt() }
        require(frames.size() == 68 && rows.size == 136)
        val boneRows = stages["boneNormals"]
        require(boneRows.size() == 136)
        fun values(row: com.fasterxml.jackson.databind.JsonNode) = FloatArray(9) { row[it].asText().toFloat() }
        fun same(actual: Float, expected: Float): Boolean = actual.isNaN() && expected.isNaN() || actual == expected ||
            actual.isFinite() && expected.isFinite() && abs(actual - expected) <= maxOf(.00001f, abs(expected) * .00001f)
        val operationSamples = mutableListOf<Map<String, Any>>()
        val nativeParents = mutableMapOf<String, FloatArray>()
        val orderedBones = boneRows.toList().sortedWith(compareBy({ it["view"].asText() }, { if (it["bone"].asText() == "root") 0 else 1 }))
        for (bone in orderedBones) {
            val frame = bone["view"].asText()
            val parent = if (bone["bone"].asText() == "root") geckoReferenceInitialNormal(reference["frameInfo"][frame]["yawRadians"].floatValue())
                else requireNotNull(nativeParents[frame])
            require(parent.zip(values(bone["before"]).toList()).all { (a, b) -> same(a, b) }) { "Native hierarchical normal parent differs" }
            val current = GeckoNormalMatrix(parent)
            val native = requireNotNull(rows[bone["view"].asText() to if (bone["bone"].asText() == "root") 0 else 1])
            val directTree = values(native["nativeBoneNormalAfter"])
            require(directTree.zip(values(bone["after"]).toList()).all { (a, b) -> same(a, b) }) { "Native transform tree normal differs" }
            val nativeRotation = native["nativeRotationRadians"]
            val nativeAxes = geckoReferenceNormalAxes(Vec3f(nativeRotation[0].floatValue(), nativeRotation[1].floatValue(), nativeRotation[2].floatValue()))
            for ((axisIndex, axis) in listOf("z", "y", "x").withIndex()) {
                val referenceAxis = values(bone["isolatedAxes"][axis])
                require(nativeAxes[axisIndex].zip(referenceAxis.toList()).all { (a, b) -> same(a, b) }) { "Native bone $axis axis differs" }
                current.rotate(nativeAxes[axisIndex])
                val expected = values(bone["axisStages"][axis])
                require(current.snapshot().zip(expected.toList()).all { (a, b) -> same(a, b) }) { "Bone normal $axis rotation differs" }
            }
            val scale = values(bone["isolatedScale"])
            val appliedScale = native["nativeAppliedScale"]
            val nativeFactors = geckoNormalScaleFactors(Vec3f(appliedScale[0].floatValue(), appliedScale[1].floatValue(), appliedScale[2].floatValue()))
            val factors = requireNotNull(nativeFactors) { "Non-finite native scale input" }
            require((0..2).all { factors[it].toBits() == scale[it * 4].toBits() }) { "Native normal scale factors differ" }
            current.scale(factors)
            val expected = values(bone["afterScale"])
            require(current.snapshot().zip(expected.toList()).all { (a, b) -> same(a, b) }) { "Bone normal scale differs" }
            if (bone["bone"].asText() == "root") nativeParents[frame] = current.snapshot()
            fun encoded(value: Float): Any = if (value.isNaN()) "NaN" else if (value == Float.POSITIVE_INFINITY) "Infinity" else if (value == Float.NEGATIVE_INFINITY) "-Infinity" else value
            operationSamples += mapOf("frame" to frame, "bone" to bone["bone"].asText(), "parentSource" to "native-hierarchy", "treeSource" to "evaluated-transform-tree", "scaleSource" to "native", "scaleFactors" to factors.map(::encoded))
        }
        require(operationSamples.size == 136 && operationSamples.count { it["scaleSource"] == "native" } == 136)
        val axes = listOf(floatArrayOf(-1f,0f,0f), floatArrayOf(1f,0f,0f), floatArrayOf(0f,0f,-1f),
            floatArrayOf(0f,0f,1f), floatArrayOf(0f,1f,0f), floatArrayOf(0f,-1f,0f))
        val identity = floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f)
        val directions = listOf(floatArrayOf(.2f,1f,-.7f),floatArrayOf(-.2f,1f,.7f))
        val rangeBytes = System.getProperty("gecko.normalScaleRange")?.let { Files.readAllBytes(Path.of(it)) }
        val rangeSamples = mutableListOf<Map<String, Any>>()
        val samples = mutableListOf<Map<String, Any>>()
        val packedLightSamples = mutableListOf<Map<String, Any>>()
        var packedControl = listOf<Float>()
        val shaderRoot = repository.resolve("src/main/resources/assets/minosoft/rendering/shader/includes/skeletal")
        val vertexSource = Files.readString(shaderRoot.resolve("vertex.glsl"))
        val bufferSource = Files.readString(shaderRoot.resolve("buffer.glsl"))
        val shadeSource = Files.readString(shaderRoot.resolve("shade.glsl"))
        var ineligible = 0; var negativeControl = 0
        check(glfwInit()); glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE); glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
        val window = glfwCreateWindow(16, 16, "Gecko scale normal history", NULL, NULL); check(window != NULL)
        try {
            glfwMakeContextCurrent(window); GL.createCapabilities()
            GeckoCapturedNormalLightProbe(light.decodeToString().removePrefix("#version 150")).use { lightProbe ->
            packedControl = listOf(lightProbe.sample(floatArrayOf(0f,1f,0f), directions), lightProbe.sample(floatArrayOf(0f,-1f,0f), directions))
            GeckoCapturedMatrixLightProbe(light.decodeToString().removePrefix("#version 150")).use { matrixProbe ->
            GeckoSkeletalVertexShadeProbe(vertexSource, bufferSource, shadeSource).use { production ->
            val identity4 = floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,0f, 0f,0f,0f,1f)
            val view90 = floatArrayOf(0f,0f,-1f,0f, 0f,1f,0f,0f, 1f,0f,0f,0f, 0f,0f,0f,1f)
            val rotatedLights = directions.map { floatArrayOf(it[2], it[1], -it[0]) }
            val viewReference = lightProbe.sample(floatArrayOf(0f,0f,-1f), rotatedLights)
            val viewShade = production.sample(floatArrayOf(1f,0f,0f), identity4, 0, geckoBlockLighting = true, view = view90)
            require(abs(viewShade - viewReference) < .00001f)
            val maskedShade = production.sample(floatArrayOf(1f,0f,0f), identity4, 0, geckoBlockLighting = true, reconstructableScale = false, view = view90)
            val previousShade = production.sample(floatArrayOf(1f,0f,0f), identity4, 0, view = view90)
            require(abs(maskedShade - previousShade) < .00001f && abs(maskedShade - viewShade) > .01f)
            for (index in listOf(31, 32, 63)) {
                val selected = production.sample(floatArrayOf(1f,0f,0f), identity4, 0, geckoBlockLighting = true, transformIndex = index, view = view90)
                val disabled = production.sample(floatArrayOf(1f,0f,0f), identity4, 0, geckoBlockLighting = true, reconstructableScale = false, transformIndex = index, view = view90)
                require(abs(selected - viewReference) < .00001f && abs(disabled - previousShade) < .00001f)
            }
            require(production.sample(floatArrayOf(1f,0f,0f), identity4, 0, unshaded = true, geckoBlockLighting = true, view = view90) == 1f)
            val up = floatArrayOf(0f,1f,0f); val down = floatArrayOf(0f,-1f,0f)
            val streamUp = production.sample(up, identity4, 0, geckoBlockLighting = true, faceNormal = up, vertexId = 4100, faceBase = 1024)
            val streamDown = production.sample(up, identity4, 0, geckoBlockLighting = true, faceNormal = down, vertexId = 4100, faceBase = 1024)
            require(abs(streamUp - packedControl[0]) < .00001f && abs(streamDown - packedControl[1]) < .00001f && abs(streamUp - streamDown) > .01f)
            require(production.sample(up, identity4, 0, unshaded = true, geckoBlockLighting = true, faceNormal = down, vertexId = 4100, faceBase = 1024) == 1f)
            rangeBytes?.let { bytes ->
                val range = Jackson.MAPPER.readTree(bytes)
                require(range["schema"].asInt() == 1 && range["observations"].size() == 16036)
                for ((index, row) in range["observations"].withIndex()) {
                    val scale = FloatArray(3) { row["scale"][it].floatValue() }
                    val matrix = floatArrayOf(scale[0],0f,0f,0f, 0f,scale[1],0f,0f, 0f,0f,scale[2],0f, 0f,0f,0f,1f)
                    for (axis in 0..2) {
                        fun packed(value: Float) = (value.coerceIn(-1f,1f)*127f).toInt()
                        val referenceByte = packed(row["reference"][axis].floatValue())
                        val nativeByte = packed(row["native"][axis].floatValue())
                        if (referenceByte == nativeByte) continue
                        val local = FloatArray(3) { if (it == axis) 1f else 0f }
                        val refNormal = FloatArray(3) { if (it == axis) referenceByte / 127f else 0f }
                        val referenceShade = lightProbe.sample(refNormal, directions)
                        val nativeShade = production.sample(local, matrix, 0, geckoBlockLighting = true)
                        rangeSamples += mapOf("index" to index, "axis" to axis, "referenceByte" to referenceByte, "nativeByte" to nativeByte,
                            "referenceShade" to referenceShade, "productionShade" to nativeShade)
                    }
                }
            }
            GeckoWorldNormalCandidateProbe(light.decodeToString().removePrefix("#version 150")).use { candidate ->
                for ((name, vertices) in frames.properties()) {
                    require(vertices.size() == 48 && packed[name].size() == 48)
                    for (quad in 0 until 12) {
                        val cube = quad / 6; val root = requireNotNull(rows[name to 0]); val record = requireNotNull(rows[name to cube])
                        val scales = listOf((0..2).map { root["referenceScale"][it].floatValue() }) +
                            if (cube == 1) listOf((0..2).map { record["referenceScale"][it].floatValue() }) else emptyList()
                        val eligible = scales.all { scale -> scale.all { it.isFinite() && it != 0f } && scale.count { it < 0f } % 2 == 0 }
                        val observed = FloatArray(3) { vertices[quad * 4][it + 5].asText().toFloat() }
                        val bytes = IntArray(3) { packed[name][quad * 4][it].asInt() }
                        val shade = lightProbe.sample(FloatArray(3) { bytes[it] / 127f }, directions)
                        val nativeCubeAngles = record["nativeCubeRotationRadians"]
                        val normalMatrix = geckoReferenceCubeNormal(values(record["nativeBoneNormalAfter"]),
                            Vec3f(nativeCubeAngles[0].floatValue(), nativeCubeAngles[1].floatValue(), nativeCubeAngles[2].floatValue()))
                        require(normalMatrix.zip(values(record["nativeCubeNormalAfter"]).toList()).all { (a, b) -> same(a, b) })
                        require(normalMatrix.zip(values(requireNotNull(capturedRows[name to cube])["normalStages"]["afterRotation"]).toList()).all { (a, b) -> same(a, b) })
                        val replay = matrixProbe.sample(axes[quad % 6], normalMatrix, directions)
                        require((0..2).all { abs(replay[it] - bytes[it] / 127f) < .00001f } && abs(replay[3] - shade) < .00001f) {
                            "Native cube normal GPU replay differs at $name quad $quad"
                        }
                        val matrix = FloatArray(16) { record["stages"]["afterRotation"][it].floatValue() }
                        // Both fixture cubes have nonzero size on all axes, so no flat-face correction applies.
                        val productionShade = production.sample(axes[quad % 6], matrix, 0, geckoBlockLighting = eligible)
                        val axis = axes[quad % 6]
                        val raw = FloatArray(3) { row -> (normalMatrix[row] * axis[0] + normalMatrix[3 + row] * axis[1]) + normalMatrix[6 + row] * axis[2] }
                        val stream = FloatArray(3) { component ->
                            packGeckoFaceNormal(raw[component])
                        }
                        val streamShade = production.sample(axis, matrix, 0, geckoBlockLighting = true, reconstructableScale = false, faceNormal = stream)
                        require(abs(streamShade - shade) < .00001f) { "Native face normal stream shader differs at $name quad $quad" }
                        packedLightSamples += mapOf("frame" to name, "quad" to quad, "packedNormal" to bytes.toList(), "shade" to shade, "productionShade" to productionShade, "nativeStreamShade" to streamShade, "nativeCubeMatrixPacked" to replay.take(3), "nativeCubeMatrixShade" to replay[3])
                        val determinant = matrix[0]*(matrix[5]*matrix[10]-matrix[6]*matrix[9]) -
                            matrix[4]*(matrix[1]*matrix[10]-matrix[2]*matrix[9]) + matrix[8]*(matrix[1]*matrix[6]-matrix[2]*matrix[5])
                        if (!eligible || determinant <= 1e-12f || observed.any { !it.isFinite() }) { ineligible++; continue }
                        val normal = axes[quad % 6]
                        val gpu = candidate.sample(normal, matrix, identity, directions)
                        val rawError = (0..2).maxOf { abs(gpu[it] - observed[it]) }
                        val packedError = (0..2).maxOf { abs(gpu[it + 4] - bytes[it] / 127f) }
                        require(rawError < .00002f && packedError <= 1.01f / 127f) { "GPU normal mismatch at $name quad $quad" }
                        if (quad == 0) {
                            val reversed = candidate.sample(FloatArray(3) { -normal[it] }, matrix, identity, directions)
                            if ((0..2).maxOf { abs(reversed[it + 4] - gpu[it + 4]) } > .1f) negativeControl++
                        }
                        samples += mapOf("frame" to name, "quad" to quad, "raw" to gpu.take(3), "packed" to gpu.slice(4..6),
                            "maxRawError" to rawError, "maxPackedError" to packedError)
                    }
                }
            }
            }
            }
            }
            require(samples.size == 552 && ineligible == 264 && negativeControl > 0 && packedLightSamples.size == 816 && abs(packedControl[0] - packedControl[1]) > .01f)
            val testSource = repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoScaleNormalHistoryGpuTest.kt")
            val candidateSource = repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWorldNormalCandidateProbe.kt")
            val lightProbeSource = repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCapturedNormalLightProbe.kt")
            val result = mutableMapOf<String, Any>("schema" to 1, "referenceSha256" to digest(refBytes), "stagesSha256" to digest(stageBytes),
                "lightSha256" to digest(light), "testSourceSha256" to digest(Files.readAllBytes(testSource)),
                "candidateSourceSha256" to digest(Files.readAllBytes(candidateSource)), "packedLightProbeSourceSha256" to digest(Files.readAllBytes(lightProbeSource)),
                "matrixProbeSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCapturedMatrixLightProbe.kt"))),
                "packedLightSamples" to packedLightSamples, "packedLightControls" to packedControl,
                "operationSamples" to operationSamples,
                "operationSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoNormalMatrix.kt"))),
                "nativeRotationSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt"))),
                "normalPackingSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLocalPositionDraw.kt"))),
                "productionProbeSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoSkeletalVertexShadeProbe.kt"))),
                "productionVertexSha256" to digest(vertexSource.toByteArray()), "productionBufferSha256" to digest(bufferSource.toByteArray()), "productionShadeSha256" to digest(shadeSource.toByteArray()), "scope" to "Experimental GPU candidate on positive-determinant scale operations and model-derived matrices; not production shader, world light or framebuffer parity",
                "comparedFaces" to samples.size, "ineligibleFaces" to ineligible, "negativeControls" to negativeControl, "samples" to samples)
            if (rangeBytes != null) result["rangeProbe"] = mapOf("inputSha256" to digest(rangeBytes), "samples" to rangeSamples,
                "scope" to "Production vertex shader on isolated normal-scale packing-boundary controls; not world or framebuffer parity")
            Files.writeString(output, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result) + "\n")
        } finally { GL.setCapabilities(null); glfwDestroyWindow(window); glfwTerminate() }
    }
}
