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
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceMeshNormals
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoFaceNormalSource
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource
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
import kotlin.math.sqrt

/** Pinned Minecraft world light function and Minosoft shade on the same GPU normals. */
class GeckoBlockLightReferenceTest {
    @Test
    fun compareCapturedWorldLights() {
        skipWithout("gecko.blockLightOutput")
        val trace = Path.of(requireNotNull(System.getProperty("gecko.worldTrace")))
        val output = Path.of(requireNotNull(System.getProperty("gecko.blockLightOutput")))
        val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
        val manifestBytes = Files.readAllBytes(trace)
        val manifest = Jackson.MAPPER.readTree(manifestBytes)
        fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val light = manifest["blockLightUniforms"]
        require(light["shader"].asText() == "rendertype_entity_cutout_no_cull")
        val source = Files.readAllBytes(trace.parent.resolve("minecraft-block-light-include.glsl"))
        require(digest(source) == "de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d" && digest(source) == light["includeSha256"].asText())
        val directions = light["directions"].map { row -> FloatArray(3) { row[it].floatValue() } }
        require(directions.size == 2 && directions.all { v -> v.all(Float::isFinite) && v.sumOf { (it * it).toDouble() } > 0.1 })
        // IViewRotMat was captured at fixture-layer bind. Convert the game
        // light vectors from view space into the native shader's world basis.
        val inverseView = manifest["drawMatrices"]["columnMajor"]["IViewRotMat"]
        require(inverseView.isArray && inverseView.size() == 9)
        val worldDirections = directions.map { value -> FloatArray(3) { row ->
            (0..2).sumOf { column -> (inverseView[column * 3 + row].floatValue() * value[column]).toDouble() }.toFloat()
        } }
        val length = sqrt(1.53f)
        val expectedWorld = listOf(floatArrayOf(.2f / length, 1f / length, -.7f / length), floatArrayOf(-.2f / length, 1f / length, .7f / length))
        require(worldDirections.zip(expectedWorld).all { (actual, expected) -> actual.indices.all { abs(actual[it] - expected[it]) < .00001f } }) {
            "Captured world light basis does not match the pinned overworld fixture"
        }
        val game = source.decodeToString().removePrefix("#version 150")
        val native = Files.readString(repository.resolve("src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/shade.glsl"))
            .replace("#include \"minosoft:tint\"", "")
        val nativeVertex = Files.readString(repository.resolve("src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/vertex.glsl"))
        val nativeBuffer = Files.readString(repository.resolve("src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/buffer.glsl"))
        require(game.contains("minecraft_mix_light") && native.contains("float getShade("))
        val vertex = """#version 330 core
            $game
            $native
            uniform vec3 gameNormal;
            uniform vec3 nativeNormal;
            uniform vec3 rawNormal;
            uniform vec3 light0;
            uniform vec3 light1;
            out vec4 observed;
            void main() {
                observed = vec4(minecraft_mix_light(light0, light1, gameNormal, vec4(1.0)).r, getShade(nativeNormal),
                    minecraft_mix_light(light0, light1, normalize(rawNormal), vec4(1.0)).r,
                    minecraft_mix_light(light0, light1, rawNormal, vec4(1.0)).r);
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
            }
        """.trimIndent()
        check(glfwInit()); glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE); glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
        val window = glfwCreateWindow(16, 16, "Gecko block lighting", NULL, NULL)
        check(window != NULL)
        try {
            glfwMakeContextCurrent(window); GL.createCapabilities()
            val shader = glCreateShader(GL_VERTEX_SHADER); glShaderSource(shader, vertex); glCompileShader(shader)
            check(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) { glGetShaderInfoLog(shader) }
            val program = glCreateProgram(); glAttachShader(program, shader)
            glTransformFeedbackVaryings(program, arrayOf("observed"), GL_INTERLEAVED_ATTRIBS); glLinkProgram(program)
            check(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) { glGetProgramInfoLog(program) }
            val vao = glGenVertexArrays(); val buffer = glGenBuffers()
            try {
                glBindVertexArray(vao); glUseProgram(program)
                glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, buffer); glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 16L, GL_STREAM_READ)
                glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, buffer)
                fun sample(normal: FloatArray, reverse: Boolean = false, nativeNormal: FloatArray = normal, rawNormal: FloatArray = normal,
                           lights: List<FloatArray> = worldDirections): FloatArray {
                    fun vector(name: String, v: FloatArray, factor: Float = 1f) = glUniform3f(glGetUniformLocation(program, name), v[0]*factor, v[1]*factor, v[2]*factor)
                    vector("gameNormal", normal); vector("nativeNormal", nativeNormal); vector("rawNormal", rawNormal)
                    vector("light0", lights[0], if (reverse) -1f else 1f); vector("light1", lights[1], if (reverse) -1f else 1f)
                    glEnable(GL_RASTERIZER_DISCARD)
                    try { glBeginTransformFeedback(GL_POINTS); glDrawArrays(GL_POINTS, 0, 1); glEndTransformFeedback() } finally { glDisable(GL_RASTERIZER_DISCARD) }
                    val result = BufferUtils.createFloatBuffer(4); glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0L, result)
                    return FloatArray(4) { result[it] }
                }
                val normals = listOf(floatArrayOf(1f,0f,0f), floatArrayOf(-1f,0f,0f), floatArrayOf(0f,1f,0f),
                    floatArrayOf(0f,-1f,0f), floatArrayOf(0f,0f,1f), floatArrayOf(0f,0f,-1f), floatArrayOf(.57735026f,.57735026f,.57735026f))
                val samples = mutableListOf<Map<String, Any>>()
                var differences = 0; var reversedDifferences = 0; var maximum = 0f
                for (normal in normals) {
                    val observed = sample(normal); val reversed = sample(normal, true)
                    fun dot(v: FloatArray): Float {
                        val len = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
                        return maxOf(0f, (v[0]*normal[0] + v[1]*normal[1] + v[2]*normal[2]) / len)
                    }
                    val expected = minOf(1f, .4f + .6f * (dot(worldDirections[0]) + dot(worldDirections[1])))
                    require(observed.all(Float::isFinite) && abs(observed[0] - expected) < .00001f)
                    val difference = abs(observed[0] - observed[1]); maximum = maxOf(maximum, difference)
                    if (difference > .01f) differences++
                    if (abs(observed[0] - reversed[0]) > .01f) reversedDifferences++
                    samples += mapOf("normal" to normal.toList(), "minecraft" to observed[0], "minosoft" to observed[1], "reversedLights" to reversed[0])
                }
                require(reversedDifferences >= 3) { "Reversed-light control did not exercise the game shader" }
                val captured = manifest["placedNormals"]
                val raw = captured["normals"]; val packed = captured["packedNormals"]
                require(captured["draw"].asInt() == manifest["placedPose"]["draw"].asInt() && raw.size() == 48 && packed.size() == 48)
                val actualQuads = mutableListOf<Map<String, Any>>()
                var nonUnit = 0; var clipped = 0; var normalizationEffect = 0; var packingEffect = 0
                for (index in 0 until 48 step 4) {
                    val rawView = FloatArray(3) { raw[index][it].floatValue() }
                    val bytes = IntArray(3) { packed[index][it].intValue() }
                    require(rawView.all(Float::isFinite) && bytes.all { it in -127..127 })
                    val world = FloatArray(3) { row -> (0..2).sumOf { column ->
                        (inverseView[column * 3 + row].floatValue() * rawView[column]).toDouble()
                    }.toFloat() }
                    val magnitude = sqrt(world.sumOf { (it * it).toDouble() }).toFloat()
                    require(magnitude.isFinite() && magnitude > 0f)
                    val normal = FloatArray(3) { world[it] / magnitude }
                    val packedView = FloatArray(3) { bytes[it] / 127f }
                    val result = sample(packedView, nativeNormal = normal, rawNormal = rawView, lights = directions)
                    require(result.all(Float::isFinite))
                    if (abs(magnitude - 1f) > .01f) nonUnit++
                    if (rawView.any { abs(it) > 1f }) clipped++
                    if (abs(result[2] - result[3]) > .01f) normalizationEffect++
                    if (abs(result[0] - result[3]) > .01f) packingEffect++
                    actualQuads += mapOf("quad" to index / 4, "rawViewNormal" to rawView.toList(), "packedNormal" to bytes.toList(),
                        "rawMagnitude" to magnitude, "minecraftShade" to result[0], "normalizedWorldShadeProxy" to result[1],
                        "normalizedMinecraftShade" to result[2], "rawMinecraftShade" to result[3])
                }
                val reflectedSamples = manifest["reflectedNormalPacking"]["rows"].map { row ->
                    val bytes = IntArray(3) { row["packed"][it].asInt() }
                    val packedNormal = FloatArray(3) { bytes[it] / 127f }
                    val observed = sample(packedNormal, lights = directions)
                    mapOf("stage" to row["stage"].asInt(), "axis" to row["axis"].asInt(),
                        "packed" to bytes.toList(), "minecraftShade" to observed[0])
                }
                require(reflectedSamples.size == 9)
                val reflectedDraw = manifest["reflectedGeckoDraw"]["packedNormals"]
                require(reflectedDraw.size() == 48)
                val reflectedGeckoSamples = (0 until 12).map { quad ->
                    val bytes = IntArray(3) { reflectedDraw[quad * 4][it].asInt() }
                    val observed = sample(FloatArray(3) { bytes[it] / 127f }, lights = directions)
                    mapOf("quad" to quad, "packed" to bytes.toList(), "minecraftShade" to observed[0])
                }
                val scaleLadderSamples = mutableListOf<Map<String, Any>>()
                val candidateScaleSamples = mutableListOf<Map<String, Any>>()
                val candidateCameraSamples = mutableListOf<Map<String, Any>>()
                val reflectedMatchedSamples = mutableListOf<Map<String, Any>>()
                val matchedSamples = mutableListOf<Map<String, Any>>()
                val liveMatchedSamples = mutableListOf<Map<String, Any>>()
                var liveResultSha256: String? = null
                var livePairSha256: String? = null
                System.getProperty("gecko.placedVertexOutput")?.let { path ->
                    val pairs = Jackson.MAPPER.readTree(Files.readAllBytes(Path.of(path)))
                    require(pairs["worldManifestSha256"].asText() == digest(manifestBytes) && pairs["pairs"].size() == 12)
                    GeckoNormalPrecisionProbe(native).use { probe -> GeckoWorldNormalCandidateProbe(game).use { candidate -> GeckoSkeletalVertexShadeProbe(nativeVertex, nativeBuffer, native).use { production ->
                        for (pair in pairs["pairs"]) {
                            val index = pair["referenceQuad"].asInt()
                            val input = pair["nativeInput"]
                            val normal = FloatArray(3) { input["localNormal"][it].floatValue() }
                            val matrix = FloatArray(16) { input["matrix"][it].floatValue() }
                            val result = probe.sample(normal, matrix, input["normalMask"].asInt())
                            // The block renderer passes the view rotation to its positive-scale lighting path.
                            val viewMatrix = FloatArray(16) { i ->
                                val column = i / 4; val row = i % 4
                                if (column < 3 && row < 3) inverseView[row * 3 + column].floatValue()
                                else if (column == row) 1f else 0f
                            }
                            val historyBytes = IntArray(3) { pair["nativeHistoryPackedNormal"][it].intValue() }
                            val productionShade = production.sample(normal, matrix, input["normalMask"].asInt(), geckoBlockLighting = true,
                                faceNormal = FloatArray(3) { historyBytes[it] / 127f }, view = viewMatrix)
                            if (index == 0) require(abs(production.sample(normal, matrix, input["normalMask"].asInt(), unshaded = true) - 1f) < .00001f)
                            val view = FloatArray(3) { raw[index * 4][it].floatValue() }
                            val bytes = IntArray(3) { packed[index * 4][it].intValue() }
                            require(input["normalMask"].asInt() == 0) { "Experimental candidate does not cover flat normals" }
                            val candidateResult = candidate.sample(normal, matrix, FloatArray(9) { inverseView[it].floatValue() }, directions)
                            val gameShade = sample(FloatArray(3) { bytes[it] / 127f }, nativeNormal = result.copyOfRange(0, 3), rawNormal = view, lights = directions)[0]
                            matchedSamples += mapOf("referenceQuad" to index, "nativeQuad" to pair["nativeQuad"].asInt(),
                                "nativeNormal" to result.copyOfRange(0, 3).toList(), "nativeHelperShade" to result[3], "nativeShade" to productionShade, "minecraftShade" to gameShade,
                                "nativeHistoryPackedNormal" to historyBytes.toList(),
                                "candidateRawNormal" to candidateResult.copyOfRange(0, 3).toList(), "candidateRawShade" to candidateResult[3],
                                "candidatePackedNormal" to candidateResult.copyOfRange(4, 7).toList(), "candidatePackedShade" to candidateResult[7])
                        }
                        val ladder = manifest["scaleNormalLadder"]["rows"]
                        require(ladder.size() == 14)
                        val angle = Math.toRadians(37.0)
                        val cosine = kotlin.math.cos(angle).toFloat(); val sine = kotlin.math.sin(angle).toFloat()
                        for (row in ladder) {
                            val scale = FloatArray(3) { row["scale"][it].floatValue() }
                            val matrix = floatArrayOf(cosine*scale[0],0f,-sine*scale[0],0f,
                                0f,scale[1],0f,0f, sine*scale[2],0f,cosine*scale[2],0f, 0f,0f,0f,1f)
                            for (axis in 0..2) {
                                val normal = FloatArray(3) { if (it == axis) 1f else 0f }
                                val bytes = IntArray(3) { row["packed"][axis][it].intValue() }
                                val gameShade = sample(FloatArray(3) { bytes[it] / 127f }, lights = directions)[0]
                                val nativeShade = production.sample(normal, matrix, 0)
                                scaleLadderSamples += mapOf("name" to row["name"].asText(), "axis" to axis, "packed" to bytes.toList(),
                                    "nativeMatrix" to matrix.toList(), "minecraftShade" to gameShade, "nativeShade" to nativeShade)
                                // This direct game MatrixStack ladder includes a single
                                // two-axis reflection as well as positive-scale controls.
                                // Other negative or singular cases have no finite candidate.
                                if (scale[0] * scale[1] * scale[2] > 0f) {
                                    val identityView = floatArrayOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)
                                    val observed = candidate.sample(normal, matrix, identityView, worldDirections)
                                    val reference = FloatArray(3) { row["normals"][axis][it].asText().toFloat() }
                                    val rawError = reference.indices.maxOf { abs(reference[it] - observed[it]) }
                                    val packedError = bytes.indices.maxOf { abs(bytes[it] / 127f - observed[it + 4]) }
                                    candidateScaleSamples += mapOf("name" to row["name"].asText(), "axis" to axis,
                                        "referenceRaw" to reference.toList(), "referencePacked" to bytes.toList(),
                                        "candidateRaw" to observed.take(3), "candidatePacked" to observed.slice(4..6),
                                        "rawError" to rawError, "packedError" to packedError)
                                }
                            }
                        }
                        require(scaleLadderSamples.size == 42)
                        val cameraRows = manifest["cameraNormalLadder"]["rows"]
                        require(cameraRows.size() == 10)
                        val modelMatrix = floatArrayOf(cosine*1.5f,0f,-sine*1.5f,0f,
                            0f,.75f,0f,0f, sine*1.25f,0f,cosine*1.25f,0f, 0f,0f,0f,1f)
                        for (row in cameraRows) {
                            val angles = listOf(row["viewDegreesX"].asInt(), row["viewDegreesY"].asInt(), row["viewDegreesZ"].asInt())
                            fun trig(degrees: Int) = Math.toRadians(degrees.toDouble()).let { kotlin.math.cos(it).toFloat() to kotlin.math.sin(it).toFloat() }
                            val (cx, sx) = trig(angles[0]); val (cy, sy) = trig(angles[1]); val (cz, sz) = trig(angles[2])
                            val ry = arrayOf(floatArrayOf(cy,0f,sy), floatArrayOf(0f,1f,0f), floatArrayOf(-sy,0f,cy))
                            val rx = arrayOf(floatArrayOf(1f,0f,0f), floatArrayOf(0f,cx,-sx), floatArrayOf(0f,sx,cx))
                            val rz = arrayOf(floatArrayOf(cz,-sz,0f), floatArrayOf(sz,cz,0f), floatArrayOf(0f,0f,1f))
                            fun multiply(a: Array<FloatArray>, b: Array<FloatArray>) = Array(3) { i -> FloatArray(3) { j ->
                                (0..2).sumOf { k -> (a[i][k] * b[k][j]).toDouble() }.toFloat()
                            } }
                            val view = multiply(multiply(ry, rx), rz)
                            val viewMatrix = MMat4f().apply {
                                clearAssign()
                                for (i in 0..2) for (j in 0..2) this[i, j] = view[i][j]
                            }
                            // Native mesh geometry has the standing turn baked in.
                            val nativeModel = MMat4f().apply {
                                clearAssign()
                                this[0, 0] = -cosine; this[2, 0] = sine
                                this[0, 2] = -sine; this[2, 2] = -cosine
                            }
                            val child = TransformInstance(1, Vec3f.EMPTY, emptyMap(), baseScale = Vec3f(1.5f, .75f, 1.25f), geckoRotationOrder = true)
                            val tree = TransformInstance(0, Vec3f.EMPTY, mapOf("bone" to child)).apply { reset() }
                            val faceSources = (0..2).map { axis ->
                                val normal = Vec3f(if (axis == 0) 1f else 0f, if (axis == 1) 1f else 0f, if (axis == 2) 1f else 0f)
                                GeckoMeshFaceNormalSource(axis * 4, 1, "camera-probe", 0, GeckoFaceNormalSource(Vec3f.EMPTY, normal))
                            }
                            val nativeNormals = tree.geckoReferenceMeshNormals(geckoReferenceInitialNormal(viewMatrix.unsafe, nativeModel.unsafe), faceSources)
                            val view4 = viewMatrix.unsafe._0.array.copyOf()
                            val inverseView = FloatArray(9) { index -> view[index / 3][index % 3] }
                            val viewLights = worldDirections.map { light -> FloatArray(3) { i ->
                                (0..2).sumOf { j -> (view[i][j] * light[j]).toDouble() }.toFloat()
                            } }
                            for (axis in 0..2) {
                                val normal = FloatArray(3) { if (it == axis) 1f else 0f }
                                val observed = candidate.sample(normal, modelMatrix, inverseView, viewLights)
                                val reference = FloatArray(3) { row["normals"][axis][it].asText().toFloat() }
                                val packed = IntArray(3) { row["packed"][axis][it].asInt() }
                                val nativeBytes = IntArray(3) { component ->
                                    val value = nativeNormals[axis][component]
                                    if (value.isNaN()) 0 else (value.coerceIn(-1f, 1f) * 127f).toInt()
                                }
                                val streamShade = production.sample(normal, modelMatrix, 0, geckoBlockLighting = true,
                                    faceNormal = FloatArray(3) { nativeBytes[it] / 127f }, view = view4)
                                val referenceShade = sample(FloatArray(3) { packed[it] / 127f }, lights = viewLights)[0]
                                candidateCameraSamples += mapOf("nativeHistoryPacked" to nativeBytes.toList(), "nativeHistoryShade" to streamShade,
                                    "referenceShade" to referenceShade, "viewDegreesX" to angles[0], "viewDegreesY" to angles[1], "viewDegreesZ" to angles[2], "axis" to axis,
                                    "referenceRaw" to reference.toList(), "referencePacked" to packed.toList(),
                                    "candidateRaw" to observed.take(3), "candidatePacked" to observed.slice(4..6),
                                    "rawError" to reference.indices.maxOf { abs(reference[it] - observed[it]) },
                                    "packedError" to packed.indices.maxOf { abs(packed[it] / 127f - observed[it + 4]) },
                                    "candidateShade" to observed[7])
                            }
                        }
                        require(candidateCameraSamples.size == 30)
                        require(pairs["reflected"]["pairs"].size() == 12)
                        for (pair in pairs["reflected"]["pairs"]) {
                            val index = pair["referenceQuad"].asInt()
                            val input = pair["nativeInput"]
                            val normal = FloatArray(3) { input["localNormal"][it].floatValue() }
                            val matrix = FloatArray(16) { input["matrix"][it].floatValue() }
                            val result = probe.sample(normal, matrix, input["normalMask"].asInt())
                            // The block path uses retained normal history even though this
                            // odd-determinant ancestor clears the reconstruction mask.
                            val viewMatrix = FloatArray(16) { i ->
                                val column = i / 4; val row = i % 4
                                if (column < 3 && row < 3) inverseView[row * 3 + column].floatValue()
                                else if (column == row) 1f else 0f
                            }
                            val historyBytes = IntArray(3) { pair["nativeHistoryPackedNormal"][it].intValue() }
                            val productionShade = production.sample(normal, matrix, input["normalMask"].asInt(),
                                geckoBlockLighting = true, reconstructableScale = false, faceNormal = FloatArray(3) { historyBytes[it] / 127f }, view = viewMatrix)
                            if (index == 0) require(abs(production.sample(normal, matrix, input["normalMask"].asInt(),
                                unshaded = true, geckoBlockLighting = true, reconstructableScale = false, view = viewMatrix) - 1f) < .00001f)
                            val incorrectReconstructionShade = production.sample(normal, matrix, input["normalMask"].asInt(),
                                geckoBlockLighting = true, reconstructableScale = true, view = viewMatrix)
                            val bytes = IntArray(3) { reflectedDraw[index * 4][it].asInt() }
                            val gameShade = sample(FloatArray(3) { bytes[it] / 127f }, lights = directions)[0]
                            reflectedMatchedSamples += mapOf("referenceQuad" to index, "nativeQuad" to pair["nativeQuad"].asInt(),
                                "nativeNormal" to result.copyOfRange(0, 3).toList(), "nativeHelperShade" to result[3], "nativeShade" to productionShade,
                                "nativeHistoryPackedNormal" to historyBytes.toList(), "incorrectReconstructionShade" to incorrectReconstructionShade, "minecraftShade" to gameShade)
                        }
                        require(reflectedMatchedSamples.any { row ->
                            abs((row.getValue("nativeShade") as Float) - (row.getValue("incorrectReconstructionShade") as Float)) > .005f
                        }) { "Double-reflection reconstruction negative control was not detected" }
                        System.getProperty("gecko.liveBlockResult")?.let { livePath ->
                            val liveBytes = Files.readAllBytes(Path.of(livePath))
                            val live = Jackson.MAPPER.readTree(liveBytes)
                            require(live["manifestSha256"].asText() == digest(manifestBytes))
                            val matrices = live["animationComparison"]["nativeRenderTransforms"]
                            val byId = matrices.properties().associate { (_, value) ->
                                value["transformId"].asInt() to FloatArray(16) { value["columnMajor"][it].floatValue() }
                            }
                            require(byId.size == 2 && byId.values.all { matrix -> matrix.all(Float::isFinite) })
                            for (pair in pairs["pairs"]) {
                                val input = pair["nativeInput"]
                                val id = input["transformId"].asInt()
                                val matrix = requireNotNull(byId[id])
                                val normal = FloatArray(3) { input["localNormal"][it].floatValue() }
                                val mask = input["normalMask"].asInt()
                                require(mask == 0) { "Experimental candidate does not cover flat normals" }
                                val shade = production.sample(normal, matrix, mask)
                                val unshaded = production.sample(normal, matrix, mask, unshaded = true)
                                val candidateResult = candidate.sample(normal, matrix, FloatArray(9) { inverseView[it].floatValue() }, directions)
                                require(abs(unshaded - 1f) < .00001f)
                                liveMatchedSamples += mapOf("referenceQuad" to pair["referenceQuad"].asInt(),
                                    "nativeQuad" to pair["nativeQuad"].asInt(), "transformId" to id,
                                    "nativeShade" to shade, "unshadedControl" to unshaded,
                                    "candidateRawNormal" to candidateResult.copyOfRange(0, 3).toList(),
                                    "candidatePackedNormal" to candidateResult.copyOfRange(4, 7).toList(),
                                    "candidateShade" to candidateResult[7])
                            }
                            require(liveMatchedSamples.size == 12)
                            liveResultSha256 = digest(liveBytes)
                            livePairSha256 = digest(Files.readAllBytes(Path.of(path)))
                        }
                    } } }
                    require(matchedSamples.size == 12 && reflectedMatchedSamples.size == 12)
                }
                // A controlled non-unit vector proves that clipping before
                // the game shader can matter even when this frame saturates.
                val clampRaw = floatArrayOf(1.4f, .2f, -.8f)
                val clampPacked = floatArrayOf(1f, 25f / 127f, -101f / 127f)
                val clampLength = sqrt(clampRaw.sumOf { (it * it).toDouble() }).toFloat()
                val clampControl = sample(clampPacked, nativeNormal = FloatArray(3) { clampRaw[it] / clampLength }, rawNormal = clampRaw)
                require(abs(clampControl[0] - clampControl[3]) > .01f)
                val outputData = mutableMapOf<String, Any?>(
                    "schema" to 1, "worldManifestSha256" to digest(manifestBytes), "includeSha256" to digest(source),
                    "directions" to directions.map { it.toList() }, "worldDirections" to worldDirections.map { it.toList() }, "samples" to samples,
                    "differentSamples" to differences, "reversedLightControls" to reversedDifferences, "maxDifference" to maximum,
                    "scaleLadderSamples" to scaleLadderSamples, "candidateScaleSamples" to candidateScaleSamples, "candidateCameraSamples" to candidateCameraSamples, "reflectedPackingSamples" to reflectedSamples, "reflectedGeckoSamples" to reflectedGeckoSamples, "reflectedMatchedSamples" to reflectedMatchedSamples, "matchedNativeSamples" to matchedSamples, "capturedQuadSamples" to actualQuads, "nonUnitQuadCount" to nonUnit, "clippedQuadCount" to clipped,
                    "normalizationEffectQuadCount" to normalizationEffect, "packingEffectQuadCount" to packingEffect,
                    "syntheticClampControl" to mapOf("rawNormal" to clampRaw.toList(), "packedNormal" to clampPacked.toList(),
                        "packedShade" to clampControl[0], "rawShade" to clampControl[3]),
                    "scope" to "GPU control using captured Minecraft lights and normals; native normalized reference normals are proxies, not native vertex capture or world pixel parity")
                if (liveResultSha256 != null) outputData["liveDrawMatrixProbe"] = mapOf(
                    "liveResultSha256" to liveResultSha256, "pairSha256" to livePairSha256,
                    "vertexShaderSha256" to digest(nativeVertex.toByteArray()), "shadeShaderSha256" to digest(Files.readAllBytes(repository.resolve("src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/shade.glsl"))),
                    "bufferShaderSha256" to digest(nativeBuffer.toByteArray()), "samples" to liveMatchedSamples,
                    "testSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoBlockLightReferenceTest.kt"))),
                    "probeSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoSkeletalVertexShadeProbe.kt"))),
                    "candidateSourceSha256" to digest(Files.readAllBytes(repository.resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWorldNormalCandidateProbe.kt"))),
                    "scope" to "GPU replay of captured native draw matrices and paired fixture normals; asynchronous game frame, not live GPU capture or framebuffer parity")
                Files.writeString(output, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(outputData))
            } finally { glDeleteBuffers(buffer); glDeleteVertexArrays(vao); glDeleteProgram(program); glDeleteShader(shader) }
        } finally { GL.setCapabilities(null); glfwDestroyWindow(window); glfwTerminate() }
    }
}
