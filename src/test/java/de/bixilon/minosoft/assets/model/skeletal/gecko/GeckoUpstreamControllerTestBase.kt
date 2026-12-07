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

package de.bixilon.minosoft.assets.model.skeletal.gecko

import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerSet
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationSpeedHandler
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawLoopType
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEventType
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.assets.model.skeletal.runtime.CemTransformProperty
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationController
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.instance.apply
import de.bixilon.minosoft.gui.rendering.skeletal.instance.index
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoNormalScaleFactors
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceCubeNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoSequentialCubePositionMatrix
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.rotateGeckoExact
import de.bixilon.minosoft.gui.rendering.skeletal.instance.rotateSkeletalQuaternionExact
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.util.json.Jackson
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.DynamicTest.dynamicTest
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Pinned upstream controller and source-native controller consume the same exported clips. */
abstract class GeckoUpstreamControllerTestBase {
    protected fun compareCandidateProcessorPoses(allowExpressions: Boolean, alligator: Boolean = false) {
        val candidate = System.getProperty("gecko.candidateGeometry")
        assumeTrue(candidate != null, "Use :geckoCandidateReferenceTest")
        val root = Path.of(requireNotNull(candidate))
        val verifier = GeckoBakedGeometryReferenceTest()
        val geometryBytes = verifier.verifiedCandidateFile(root, "fixture.geo.json")
        val animationBytes = verifier.verifiedCandidateFile(root, "fixture.animation.json")
        val parser = GeckoLibParser()
        val models = parser.parseGeometry(ResourceLocation.of("acceptance:geo/fixture.geo.json"), geometryBytes.inputStream()).models
        assumeTrue(models.size == 1, "Candidate processor comparison requires one geometry")
        val model = models.single()
        val clips = parser.parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), animationBytes.inputStream())
        if (!allowExpressions) GeckoUpstreamAnimationTest().requireCandidateSupportedConstants(animationBytes, clips)
        else if (alligator) {
            require(model.identifier == "geometry.sf_nba.alligator" && clips.keys == setOf("animation.sf_nba.alligator.idle", "animation.sf_nba.alligator.walk", "animation.sf_nba.alligator.swim", "animation.sf_nba.alligator.bite", "animation.sf_nba.alligator.baby_transform"))
            assertEquals("58c053fc6d35e506644f5c041792eea9650fb834817716051a5d07a2e43df1ae", digest(root.resolve("fixture.animation.json"), "SHA-256"))
            assertEquals("3a0b9fe19317c7f44fe85fa1a1bdf46f63b392a3965763bdcd24126705d91aaa", digest(root.resolve("fixture.geo.json"), "SHA-256"))
        }
        else {
            require(model.identifier == "geometry.sf_nba.firefly" && clips.keys == setOf("animation.sf_nba.firefly.fly")) { "Expression comparison is restricted to the pinned firefly fixture" }
            assertEquals("2a376f28dfa5facc1c4ba454d328ba468bad09d48ff0fc9f4c7cc9e76716c580", digest(root.resolve("fixture.animation.json"), "SHA-256"))
            assertEquals("e06f60bbdd19a84e580f6e7479ef2b8d6711bf26a5c3062821f35e70b3501e53", digest(root.resolve("fixture.geo.json"), "SHA-256"))
        }
        assumeTrue(clips.isNotEmpty() && clips.size <= 16 && model.bones.size in 1..256 && model.bones.values.sumOf { it.cubes.size } <= 128,
            "Candidate processor comparison requires at most sixteen clips, 256 bones and 128 cubes")
        val unknown = clips.values.flatMap { it.channels.keys }.filterNot { it in model.bones }.distinct()
        require(unknown.isEmpty()) { "Animation references unknown bones: $unknown" }
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null }, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.forEachIndexed { index, path -> assertEquals(UPSTREAM_HASHES[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val embedded = Files.createTempFile("gecko-candidate-processor-", ".jar")
        try {
            ZipFile(jars.first().toFile()).use { archive ->
                val entry = requireNotNull(archive.getEntry("META-INF/jars/mclib-20.jar"))
                require(entry.size in 1..16L * 1024 * 1024)
                archive.getInputStream(entry).use { Files.write(embedded, it.readNBytes(16 * 1024 * 1024 + 1)) }
                require(Files.size(embedded) == entry.size)
            }
            URLClassLoader((jars + listOf(embedded)).map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
                val differences = mutableListOf<String>()
                for ((name, clip) in clips.toSortedMap()) {
                    val upstream = Upstream(loader, animationBytes, geometryBytes, 1.0, 0, name, model.bones.keys.toList())
                    val fields = listOf("PosX", "PosY", "PosZ", "RotX", "RotY", "RotZ", "ScaleX", "ScaleY", "ScaleZ")
                    val base = model.bones.keys.associateWith { bone -> fields.associateWith { upstream.boneValue(bone, "get$it") } }
                    upstream.process(0.0); upstream.process(1.0)
                    // Direct pose sampling cannot represent a controller's loop-reset update.
                    val samples = if (allowExpressions) listOf(0f, 0.017f, 0.037f, 0.11f, 0.35f, 0.73f).filter { it < clip.lengthSeconds }
                        else listOf(0f, 0.25f, 0.5f, 0.75f).map { clip.lengthSeconds * it }
                    require(samples.isNotEmpty()) { "$name has no within-clip samples" }
                    for (seconds in samples) {
                        if (allowExpressions) {
                            upstream.setMolang("query.anim_time", seconds.toDouble())
                            upstream.setMolang("q.anim_time", seconds.toDouble())
                        }
                        upstream.process(1.0 + seconds * 20.0)
                        val context = GeckoLibAnimationState(seconds, data = mapOf("q.anim_time" to seconds.toDouble())).expressionContext()
                        // Upstream's test controller uses thenLoop, overriding the authored loop type.
                        val pose = SkeletalAnimationEvaluator.evaluate(clip.copy(loop = de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.LOOP), seconds, context)
                        for (bone in model.bones.keys) {
                            val state = pose.bones[bone] ?: de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose()
                            val rest = base.getValue(bone)
                            val expected = mapOf(
                                "PosX" to (rest.getValue("PosX") + state.translation.x),
                                "PosY" to (rest.getValue("PosY") + state.translation.y),
                                "PosZ" to (rest.getValue("PosZ") + state.translation.z),
                                "RotX" to (rest.getValue("RotX") - Math.toRadians(state.rotation.x.toDouble()).toFloat()),
                                "RotY" to (rest.getValue("RotY") - Math.toRadians(state.rotation.y.toDouble()).toFloat()),
                                "RotZ" to (rest.getValue("RotZ") + Math.toRadians(state.rotation.z.toDouble()).toFloat()),
                                "ScaleX" to (rest.getValue("ScaleX") * state.scale.x),
                                "ScaleY" to (rest.getValue("ScaleY") * state.scale.y),
                                "ScaleZ" to (rest.getValue("ScaleZ") * state.scale.z),
                            )
                            for ((field, local) in expected) {
                                val reference = upstream.boneValue(bone, "get$field")
                                if ((!reference.isFinite() || !local.isFinite() || kotlin.math.abs(reference - local) > 0.0001f) && differences.size < 100) differences += "$name at $seconds s $bone.$field: upstream=$reference local=$local"
                            }
                        }
                    }
                }
                assertTrue(differences.isEmpty(), differences.joinToString("; "))
                if (alligator) {
                    val name = "animation.sf_nba.alligator.bite"
                    val upstream = Upstream(loader, animationBytes, geometryBytes, 1.0, 0, name, model.bones.keys.toList(), respectClipLoop = true)
                    val base = listOf("headRot", "lower_jaw").associateWith { upstream.boneValue(it, "getRotX") }
                    val raw = GeckoLibRawAnimation.begin().thenPlay(name)
                    val local = GeckoLibControllerSet(clips, listOf(GeckoLibControllerDefinition(name = "main", transitionSeconds = 0f,
                        predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.PlayRaw(raw) })))
                    var previous = 0.0
                    val lifecycleDifferences = mutableListOf<String>()
                    val observedHead = mutableSetOf<Float>()
                    var postEndSamples = 0
                    for (tick in listOf(0.0, 1.0, 1.34, 1.74, 2.7, 8.0, 11.0, 15.6, 16.0, 20.0)) {
                        upstream.process(tick)
                        val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat()))
                        previous = tick
                        for (bone in base.keys) {
                            val rotation = pose.bones[bone]?.rotation?.x ?: 0f
                            val actual = base.getValue(bone) - Math.toRadians(rotation.toDouble()).toFloat()
                            val expected = upstream.boneValue(bone, "getRotX")
                            if (bone == "headRot") observedHead += expected
                            if (!actual.isFinite() || !expected.isFinite() || kotlin.math.abs(actual - expected) > 0.0001f) lifecycleDifferences += "tick $tick $bone: upstream=$expected local=$actual"
                        }
                        if (tick > 11.0) postEndSamples++
                    }
                    assertTrue(observedHead.size > 1, "Bite lifecycle did not exercise an animated head")
                    assertTrue(postEndSamples >= 3, "Bite lifecycle did not sample after its 10-tick duration")
                    assertTrue(lifecycleDifferences.isEmpty(), lifecycleDifferences.joinToString("; "))
                }
            }
        } finally { Files.deleteIfExists(embedded) }
    }

    /** Captures real GeckoLib renderer vertices for paired candidate diagnostics. */
    protected fun captureCandidateReferenceVertices(allowNaturalistExpressions: Boolean, alligator: Boolean = false, scaleLadder: Boolean = false) {
        val candidate = System.getProperty("gecko.candidateGeometry")
        val output = System.getProperty("gecko.candidateVerticesOutput")
        assumeTrue(candidate != null && output != null, "Use :geckoCandidateCaptureTest")
        val root = Path.of(requireNotNull(candidate))
        val verifier = GeckoBakedGeometryReferenceTest()
        val geometryBytes = verifier.verifiedCandidateFile(root, "fixture.geo.json")
        val animationBytes = verifier.verifiedCandidateFile(root, "fixture.animation.json")
        val manifest = Jackson.MAPPER.readTree(root.resolve("manifest.json").toFile())
        assumeTrue(manifest["textures"]?.isArray == true && manifest["textures"].size() == 1, "Candidate reference capture requires one texture")
        if (scaleLadder) require(manifest["fixtureKind"]?.asText() == "scale-ladder")
        val parser = GeckoLibParser()
        val models = parser.parseGeometry(ResourceLocation.of("acceptance:geo/fixture.geo.json"), geometryBytes.inputStream()).models
        assumeTrue(models.size == 1, "Candidate reference capture requires one geometry")
        val model = models.single()
        val clips = parser.parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), animationBytes.inputStream())
        if (alligator) {
            require(model.identifier == "geometry.sf_nba.alligator" && clips.size == 5)
            assertEquals("58c053fc6d35e506644f5c041792eea9650fb834817716051a5d07a2e43df1ae", digest(root.resolve("fixture.animation.json"), "SHA-256"))
            assertEquals("3a0b9fe19317c7f44fe85fa1a1bdf46f63b392a3965763bdcd24126705d91aaa", digest(root.resolve("fixture.geo.json"), "SHA-256"))
        } else if (allowNaturalistExpressions) {
            require(model.identifier == "geometry.sf_nba.firefly" && clips.keys == setOf("animation.sf_nba.firefly.fly"))
            assertEquals("2a376f28dfa5facc1c4ba454d328ba468bad09d48ff0fc9f4c7cc9e76716c580", digest(root.resolve("fixture.animation.json"), "SHA-256"))
            assertEquals("e06f60bbdd19a84e580f6e7479ef2b8d6711bf26a5c3062821f35e70b3501e53", digest(root.resolve("fixture.geo.json"), "SHA-256"))
        } else GeckoUpstreamAnimationTest().requireCandidateSupportedConstants(animationBytes, clips)
        assumeTrue(clips.isNotEmpty() && clips.size <= (if (scaleLadder) 16 else 8) && model.bones.size in 1..64 && model.bones.values.sumOf { it.cubes.size } in 1..64,
            "Candidate reference capture requires 1..8 clips, 1..64 bones and 1..64 cubes")
        if (scaleLadder) require(clips.size == 16 && model.bones.size == 2 && model.bones.values.sumOf { it.cubes.size } == 2)
        assumeTrue(model.bones.values.any { !it.defaultHidden && it.cubes.isNotEmpty() }, "Candidate reference capture has no visible cubes")
        require(clips.values.flatMap { it.channels.keys }.all { it in model.bones }) { "Animation references unknown bone" }
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null }, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.forEachIndexed { index, path -> assertEquals(UPSTREAM_HASHES[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val embedded = Files.createTempFile("gecko-candidate-vertex-reference-", ".jar")
        try {
            ZipFile(jars.first().toFile()).use { archive ->
                val entry = requireNotNull(archive.getEntry("META-INF/jars/mclib-20.jar"))
                require(entry.size in 1..16L * 1024 * 1024)
                archive.getInputStream(entry).use { Files.write(embedded, it.readNBytes(16 * 1024 * 1024 + 1)) }
                require(Files.size(embedded) == entry.size)
            }
            URLClassLoader((jars + listOf(embedded)).map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
                val firstClip = clips.keys.sorted().first()
                val neutral = Upstream(loader, animationBytes, geometryBytes, 1.0, 0, firstClip, model.bones.keys.toList())
                val packNormal = if (scaleLadder) loader.loadClass("net.minecraft.class_4584").getMethod("method_24212", Float::class.javaPrimitiveType) else null
                val intermediateOutput = if (scaleLadder) System.getProperty("gecko.scaleIntermediateOutput") else null
                val cubeAuditOutput = if (scaleLadder) System.getProperty("gecko.scaleCubeAuditOutput") else null
                val intermediate = mutableListOf<Map<String, Any>>()
                val cubeAudit = mutableListOf<Map<String, Any>>()
                val boneNormalAudit = mutableListOf<Map<String, Any>>()
                val nativeCubeAudit = mutableListOf<Map<String, Any>>()
                val auditBinding = if (cubeAuditOutput != null) SkeletalModelBinder.bind(parser.attachAnimations(model, clips)) else null
                val document = Jackson.MAPPER.createObjectNode().apply {
                    put("schema", 1); put("kind", if (scaleLadder) "geckolib-scale-ladder-reference" else "geckolib-candidate-renderer-vertices")
                    put("candidateManifestSha256", digest(root.resolve("manifest.json"), "SHA-256"))
                    put("geometrySha256", digest(root.resolve("fixture.geo.json"), "SHA-256"))
                    put("animationSha256", digest(root.resolve("fixture.animation.json"), "SHA-256"))
                    put("geckoSha512", UPSTREAM_HASHES[0]); put("minecraftSha256", UPSTREAM_HASHES[1])
                    put("scope", "GeckoLib recursive renderer and animation processor with startup epoch aligned; not a game framebuffer")
                    val frames = putObject("frames")
                    val frameInfo = if (scaleLadder) putObject("frameInfo") else null
                    val packedNormals = if (scaleLadder) putObject("packedNormals") else null
                    fun capture(file: String, upstream: Upstream, yaw: Float, clipName: String? = null, seconds: Float = 0f) {
                        val rows = frames.putArray(file)
                        val packedRows = packedNormals?.putArray(file)
                        var currentBoneMatrix: FloatArray? = null
                        var currentCubeStages: Map<String, Any>? = null
                        var currentBoneStages: Map<String, Any>? = null
                        val boneObserver: ((Any, Any) -> Unit)? = if (cubeAuditOutput != null || intermediateOutput != null && file == "clip-12-sample-3.png") { stack, bone ->
                            val stackType = stack.javaClass
                            val matrixType = loader.loadClass("org.joml.Matrix4f")
                            val matrixInterface = loader.loadClass("org.joml.Matrix4fc")
                            fun matrixOf(value: Any): Any = value.javaClass.getMethod("method_23760").invoke(value).let { it.javaClass.getMethod("method_23761").invoke(it) }
                            fun normalOf(value: Any): Any = value.javaClass.getMethod("method_23760").invoke(value).let { it.javaClass.getMethod("method_23762").invoke(it) }
                            val normalType = loader.loadClass("org.joml.Matrix3f")
                            val normalInterface = loader.loadClass("org.joml.Matrix3fc")
                            fun normalArray(value: Any): List<Any> = FloatArray(9).also {
                                normalType.getMethod("get", FloatArray::class.java).invoke(value, it)
                            }.map { value -> if (value.isNaN()) "NaN" else if (value == Float.POSITIVE_INFINITY) "Infinity" else if (value == Float.NEGATIVE_INFINITY) "-Infinity" else value }
                            fun array(value: Any): List<Float> = FloatArray(16).also { matrixType.getMethod("get", FloatArray::class.java).invoke(value, it) }.toList()
                            val parent = matrixOf(stack)
                            val localStack = stackType.getConstructor().newInstance()
                            val sequentialStack = stackType.getConstructor().newInstance()
                            matrixType.getMethod("set", matrixInterface).invoke(matrixOf(sequentialStack), parent)
                            val parentNormal = normalArray(normalOf(stack))
                            normalType.getMethod("set", normalInterface).invoke(normalOf(sequentialStack), normalOf(stack))
                            val util = loader.loadClass("software.bernie.geckolib.util.RenderUtils")
                            val prep = util.getMethod("prepMatrixForBone", stackType, loader.loadClass("software.bernie.geckolib.core.animatable.model.CoreGeoBone"))
                            prep.invoke(null, localStack, bone); prep.invoke(null, sequentialStack, bone)
                            if (cubeAuditOutput != null) {
                                val boneType = loader.loadClass("software.bernie.geckolib.core.animatable.model.CoreGeoBone")
                                val stepStack = stackType.getConstructor().newInstance()
                                matrixType.getMethod("set", matrixInterface).invoke(matrixOf(stepStack), parent)
                                normalType.getMethod("set", normalInterface).invoke(normalOf(stepStack), normalOf(stack))
                                val localRotation = stackType.getConstructor().newInstance()
                                val localScale = stackType.getConstructor().newInstance()
                                val rotate = util.getMethod("translateAndRotateMatrixForBone", stackType, boneType)
                                val scale = util.getMethod("scaleMatrixForBone", stackType, boneType)
                                val away = util.getMethod("translateAwayFromPivotPoint", stackType, boneType)
                                rotate.invoke(null, stepStack, bone); rotate.invoke(null, localRotation, bone)
                                val afterRotation = normalArray(normalOf(stepStack))
                                val axesStack = stackType.getConstructor().newInstance()
                                normalType.getMethod("set", normalInterface).invoke(normalOf(axesStack), normalOf(stack))
                                val getters = listOf("getRotX", "getRotY", "getRotZ").map { bone.javaClass.getMethod(it) }
                                val setters = listOf("setRotX", "setRotY", "setRotZ").map { bone.javaClass.getMethod(it, Float::class.javaPrimitiveType) }
                                val angles = getters.map { it.invoke(bone) as Float }
                                val axisStages = linkedMapOf<String, Any>()
                                val isolatedAxes = linkedMapOf<String, Any>()
                                try {
                                    for (axis in listOf(2, 1, 0)) {
                                        for (component in 0..2) setters[component].invoke(bone, if (component == axis) angles[component] else 0f)
                                        val isolatedAxis = stackType.getConstructor().newInstance()
                                        val axisRotate = util.getMethod("rotateMatrixAroundBone", stackType, boneType)
                                        axisRotate.invoke(null, axesStack, bone); axisRotate.invoke(null, isolatedAxis, bone)
                                        axisStages[listOf("x", "y", "z")[axis]] = normalArray(normalOf(axesStack))
                                        isolatedAxes[listOf("x", "y", "z")[axis]] = normalArray(normalOf(isolatedAxis))
                                    }
                                } finally { for (component in 0..2) setters[component].invoke(bone, angles[component]) }
                                scale.invoke(null, stepStack, bone); scale.invoke(null, localScale, bone)
                                val afterScale = normalArray(normalOf(stepStack))
                                away.invoke(null, stepStack, bone)
                                val afterAway = normalArray(normalOf(stepStack))
                                require(afterAway == normalArray(normalOf(sequentialStack))) { "Bone stage sequence differs from renderer" }
                                boneNormalAudit += mapOf("view" to file, "bone" to bone.javaClass.getMethod("getName").invoke(bone).toString(),
                                    "before" to parentNormal, "local" to normalArray(normalOf(localStack)), "after" to afterAway,
                                    "afterRotation" to afterRotation, "afterScale" to afterScale,
                                    "isolatedRotation" to normalArray(normalOf(localRotation)), "isolatedScale" to normalArray(normalOf(localScale)),
                                    "axisStages" to axisStages, "isolatedAxes" to isolatedAxes)
                            }
                            val combined = matrixType.getConstructor(matrixInterface).newInstance(parent)
                            matrixType.getMethod("mul", matrixInterface).invoke(combined, matrixOf(localStack))
                            currentBoneStages = mapOf("bone" to bone.javaClass.getMethod("getName").invoke(bone).toString(),
                                "parentMatrixColumnMajor" to array(parent), "localMatrixColumnMajor" to array(matrixOf(localStack)),
                                "sequentialMatrixColumnMajor" to array(matrixOf(sequentialStack)), "parentTimesLocalColumnMajor" to array(combined))
                        } else null
                        val cubeObserver: ((Any, Any) -> Unit)? = if (cubeAuditOutput != null || (intermediateOutput != null && file == "clip-12-sample-3.png")) { stack, cube ->
                            val entry = stack.javaClass.getMethod("method_23760").invoke(stack)
                            val matrix = entry.javaClass.getMethod("method_23761").invoke(entry)
                            val normalMatrix = entry.javaClass.getMethod("method_23762").invoke(entry)
                            currentBoneMatrix = FloatArray(16).also { matrix.javaClass.getMethod("get", FloatArray::class.java).invoke(matrix, it) }
                            val stackType = stack.javaClass
                            val matrixType = loader.loadClass("org.joml.Matrix4f")
                            val matrixInterface = loader.loadClass("org.joml.Matrix4fc")
                            val working = stackType.getConstructor().newInstance()
                            val workingEntry = stackType.getMethod("method_23760").invoke(working)
                            val workingMatrix = workingEntry.javaClass.getMethod("method_23761").invoke(workingEntry)
                            matrixType.getMethod("set", matrixInterface).invoke(workingMatrix, matrix)
                            val normalType = loader.loadClass("org.joml.Matrix3f")
                            val normalInterface = loader.loadClass("org.joml.Matrix3fc")
                            val workingNormal = workingEntry.javaClass.getMethod("method_23762").invoke(workingEntry)
                            normalType.getMethod("set", normalInterface).invoke(workingNormal, normalMatrix)
                            fun snapshotNormal(source: Any = workingNormal): List<Any> = FloatArray(9).also {
                                normalType.getMethod("get", FloatArray::class.java).invoke(source, it)
                            }.map { value -> if (value.isNaN()) "NaN" else if (value == Float.POSITIVE_INFINITY) "Infinity" else if (value == Float.NEGATIVE_INFINITY) "-Infinity" else value }
                            fun snapshot(): List<Float> = FloatArray(16).also { matrixType.getMethod("get", FloatArray::class.java).invoke(workingMatrix, it) }.toList()
                            val util = loader.loadClass("software.bernie.geckolib.util.RenderUtils")
                            val cubeType = loader.loadClass("software.bernie.geckolib.cache.object.GeoCube")
                            val stages = linkedMapOf<String, Any>("before" to snapshot())
                            val normalStages = linkedMapOf<String, Any>("before" to snapshotNormal())
                            for ((name, method) in listOf("afterPivot" to "translateToPivotPoint", "afterRotation" to "rotateMatrixAroundCube", "afterAway" to "translateAwayFromPivotPoint")) {
                                util.getMethod(method, stackType, cubeType).invoke(null, working, cube)
                                stages[name] = snapshot(); normalStages[name] = snapshotNormal()
                            }
                            currentCubeStages = stages
                            if (cubeAuditOutput != null) {
                                val isolated = stackType.getConstructor().newInstance()
                                util.getMethod("rotateMatrixAroundCube", stackType, cubeType).invoke(null, isolated, cube)
                                val isolatedEntry = stackType.getMethod("method_23760").invoke(isolated)
                                val isolatedNormal = isolatedEntry.javaClass.getMethod("method_23762").invoke(isolatedEntry)
                                cubeAudit += mapOf("view" to file, "cube" to cubeAudit.count { it["view"] == file }, "stages" to stages, "normalStages" to normalStages, "isolatedNormalRotation" to snapshotNormal(isolatedNormal))
                            }
                        } else null
                        val observer: ((Any, Any) -> Unit)? = if (intermediateOutput != null && file == "clip-12-sample-3.png") { quad, matrix ->
                            val values = FloatArray(16)
                            matrix.javaClass.getMethod("get", FloatArray::class.java).invoke(matrix, values)
                            val source = quad.javaClass.getMethod("vertices").invoke(quad) as Array<*>
                            val local = source.map { vertex ->
                                requireNotNull(vertex)
                                val position = vertex.javaClass.getMethod("position").invoke(vertex)
                                val xyz = listOf("x", "y", "z").map { axis -> position.javaClass.getMethod(axis).invoke(position) as Float }
                                xyz + listOf(vertex.javaClass.getMethod("texU").invoke(vertex) as Float, vertex.javaClass.getMethod("texV").invoke(vertex) as Float)
                            }
                            require(values.all(Float::isFinite) && local.size == 4 && local.flatten().all(Float::isFinite))
                            intermediate += mapOf("referenceQuad" to intermediate.size, "matrixColumnMajor" to values.toList(),
                                "boneMatrixColumnMajor" to requireNotNull(currentBoneMatrix).toList(), "boneStages" to requireNotNull(currentBoneStages),
                                "cubeStages" to requireNotNull(currentCubeStages), "localVertices" to local)
                        } else null
                        val vertices = upstream.rootNames.flatMap { verifier.upstreamRender(loader, upstream.bone(it), hierarchy = true, yaw = yaw, quadObserver = observer, cubeObserver = cubeObserver, boneObserver = boneObserver) }
                        require(vertices.isNotEmpty() && vertices.size <= 64 * 24 && vertices.size % 4 == 0)
                        if (cubeAuditOutput != null) {
                            val binding = requireNotNull(auditBinding)
                            val ids = AtomicInteger(1)
                            val tree = BakedSkeletalTransform(0, Vec3f.EMPTY, binding.model.transforms.mapValues { it.value.bake(ids) }).instance()
                            tree.reset()
                            val pose = clipName?.let { SkeletalAnimationEvaluator.evaluate(clips.getValue(it), seconds) }
                            pose?.apply(tree.index(), SkeletalContentFormat.GECKOLIB)
                            val initialPosition = MMat4f().apply { clearAssign(); rotateSkeletalQuaternionExact(Vec3f(0f, yaw, 0f)) }
                            val nativePositionMatrices = tree.geckoSequentialPositionMatrices(initialPosition.unsafe)
                            tree.transform(initialPosition.unsafe)
                            val nativeNormalMatrices = tree.geckoReferenceNormalMatrices(geckoReferenceInitialNormal(yaw))
                            fun encodedNormal(value: Float): Any = if (value.isNaN()) "NaN" else if (value == Float.POSITIVE_INFINITY) "Infinity" else if (value == Float.NEGATIVE_INFINITY) "-Infinity" else value
                            val rootBone = tree.children.getValue("root")
                            val rootElement = binding.model.elements.getValue("root")
                            val cubes = listOf(rootElement.children.getValue("cube_0"), rootElement.children.getValue("arm").children.getValue("cube_0"))
                            val bones = listOf(rootBone, rootBone.children.getValue("arm"))
                            val sequential = MMat4f().apply { clearAssign(); rotateSkeletalQuaternionExact(Vec3f(0f, yaw, 0f)) }
                            cubes.forEachIndexed { index, cube ->
                                val bone = bones[index]
                                val boneName = if (index == 0) "root" else "arm"
                                val bonePose = pose?.bones?.get(boneName) ?: SkeletalBonePose()
                                val referenceScale = listOf("getScaleX", "getScaleY", "getScaleZ").map { upstream.boneValue(boneName, it) }
                                val referenceRotation = listOf("getRotX", "getRotY", "getRotZ").map { upstream.boneValue(boneName, it) }
                                val nativeProperties = bone.partProperties()
                                val nativeRotation = listOf(CemTransformProperty.ROTATE_X, CemTransformProperty.ROTATE_Y, CemTransformProperty.ROTATE_Z).map { nativeProperties.getValue(it) }
                                val nativeAppliedScale = listOf(CemTransformProperty.SCALE_X, CemTransformProperty.SCALE_Y, CemTransformProperty.SCALE_Z).map { nativeProperties.getValue(it) }
                                sequential.translateAssign(Vec3f(bonePose.translation.x, bonePose.translation.y, -bonePose.translation.z) / 16f)
                                sequential.translateAssign(bone.pivot)
                                sequential.rotateGeckoExact(bone.baseRotation + Vec3f(bonePose.rotation.x, -bonePose.rotation.y, -bonePose.rotation.z).rad)
                                sequential.scaleAssign(Vec3f(bone.baseScale.x * bonePose.scale.x, bone.baseScale.y * bonePose.scale.y, bone.baseScale.z * bonePose.scale.z))
                                sequential.translateAssign(bone.nPivot)
                                val sequentialBefore = sequential._0.array.mapIndexed { i, value -> value * if (i / 4 == 0 || i / 4 == 2) -1f else 1f }
                                val rotation = requireNotNull(cube.rotation); val pivot = requireNotNull(rotation.origin) / 16f
                                val angles = -rotation.value.rad
                                val sequentialCube = MMat4f().apply { set(sequential.unsafe) }
                                fun sequentialSnapshot(): List<Float> = sequentialCube._0.array.mapIndexed { i, value -> value * if (i / 4 == 0 || i / 4 == 2) -1f else 1f }
                                val sequentialCubeStages = linkedMapOf<String, Any>("before" to sequentialSnapshot())
                                val towardPivot = FloatArray(4) { row ->
                                    val z = sequentialCube[row, 2] * pivot.z + sequentialCube[row, 3]
                                    val y = sequentialCube[row, 1] * pivot.y + z
                                    sequentialCube[row, 0] * pivot.x + y
                                }
                                for (row in 0..3) sequentialCube[row, 3] = towardPivot[row]
                                sequentialCubeStages["afterPivot"] = sequentialSnapshot()
                                sequentialCube.rotateGeckoExact(Vec3f(angles.x, -angles.y, angles.z)); sequentialCubeStages["afterRotation"] = sequentialSnapshot()
                                val sequentialReassociated = FloatArray(4) { row ->
                                    val z = sequentialCube[row, 2] * -pivot.z + sequentialCube[row, 3]
                                    val y = sequentialCube[row, 1] * -pivot.y + z
                                    sequentialCube[row, 0] * -pivot.x + y
                                }
                                sequentialCube.translateAssign(-pivot); sequentialCubeStages["afterAway"] = sequentialSnapshot()
                                for (row in 0..3) sequentialCube[row, 3] = sequentialReassociated[row]
                                val matrix = MMat4f().apply { set(bones[index].matrix.unsafe) }
                                fun snapshot(): List<Float> = matrix._0.array.mapIndexed { i, value -> value * if (i / 4 == 0 || i / 4 == 2) -1f else 1f }
                                val stages = linkedMapOf<String, Any>("before" to snapshot())
                                matrix.translateAssign(pivot); stages["afterPivot"] = snapshot()
                                matrix.rotateGeckoExact(Vec3f(angles.x, -angles.y, angles.z)); stages["afterRotation"] = snapshot()
                                val reassociated = FloatArray(4) { row ->
                                    val z = matrix[row, 2] * -pivot.z + matrix[row, 3]
                                    val y = matrix[row, 1] * -pivot.y + z
                                    matrix[row, 0] * -pivot.x + y
                                }
                                matrix.translateAssign(-pivot); stages["afterAway"] = snapshot()
                                for (row in 0..3) matrix[row, 3] = reassociated[row]
                                val nativeCubeRotation = Vec3f(angles.x, -angles.y, angles.z)
                                val nativeCubeNormal = geckoReferenceCubeNormal(requireNotNull(nativeNormalMatrices[bone.id]), nativeCubeRotation)
                                val nativeTreeCubePosition = geckoSequentialCubePositionMatrix(requireNotNull(nativePositionMatrices[bone.id]), pivot, nativeCubeRotation)
                                nativeCubeAudit += mapOf("view" to file, "cube" to index, "stages" to stages,
                                    "nativeCubeNormalAfter" to nativeCubeNormal.map(::encodedNormal),
                                    "nativeCubeRotationRadians" to listOf(nativeCubeRotation.x, nativeCubeRotation.y, nativeCubeRotation.z),
                                    "sequentialBoneMatrixColumnMajor" to sequentialBefore,
                                    "nativeTreeSequentialBoneColumnMajor" to requireNotNull(nativePositionMatrices[bone.id])._0.array.mapIndexed { i, value -> value * if (i / 4 == 0 || i / 4 == 2) -1f else 1f },
                                    "nativeTreeSequentialCubeColumnMajor" to nativeTreeCubePosition._0.array.mapIndexed { i, value -> value * if (i / 4 == 0 || i / 4 == 2) -1f else 1f },
                                    "sequentialCubeStages" to sequentialCubeStages,
                                    "referenceScale" to referenceScale, "nativeScale" to listOf(bonePose.scale.x, bonePose.scale.y, bonePose.scale.z),
                                    "referenceRotationRadians" to referenceRotation, "nativeRotationRadians" to nativeRotation, "nativeAppliedScale" to nativeAppliedScale,
                                    "nativeBoneNormalAfter" to requireNotNull(nativeNormalMatrices[bone.id]).map(::encodedNormal),
                                    "sequentialReassociatedMatrixColumnMajor" to sequentialSnapshot(), "reassociatedMatrixColumnMajor" to snapshot())
                            }
                        }
                        var nonfinite = 0; var extreme = 0
                        for (v in vertices) {
                            val row = rows.addArray()
                            val packedRow = packedRows?.addArray()
                            listOf(v.x, v.y, v.z, v.u, v.v).forEach { value -> require(value.isFinite()); row.add(value) }
                            for (value in listOf(v.nx, v.ny, v.nz)) {
                                if (packedRow != null) packedRow.add((requireNotNull(packNormal).invoke(null, value) as Byte).toInt())
                                if (!value.isFinite()) {
                                    require(scaleLadder) { "Non-finite reference normal" }
                                    nonfinite++; row.add(if (value.isNaN()) "NaN" else if (value > 0) "Infinity" else "-Infinity")
                                } else {
                                    if (kotlin.math.abs(value) > 1_000_000f) extreme++
                                    row.add(value)
                                }
                            }
                        }
                        frameInfo?.putObject(file)?.apply {
                            put("vertices", vertices.size); put("nonfiniteNormalComponents", nonfinite); put("extremeNormalComponents", extreme)
                            if (clipName != null) put("clip", clipName) else putNull("clip")
                            put("seconds", seconds); put("yawRadians", yaw)
                            put("safeForStandardReferenceRenderer", nonfinite == 0 && extreme == 0)
                        }
                    }
                    val yaws = if (allowNaturalistExpressions && !alligator) (0 until 360 step 45).toList() else listOf(0, 90, 180, 270)
                    for (degrees in yaws) capture("yaw-$degrees.png", neutral, Math.toRadians(degrees.toDouble()).toFloat())
                    clips.toSortedMap().entries.forEachIndexed { index, (name, clip) ->
                        val upstream = Upstream(loader, animationBytes, geometryBytes, 1.0, 0, name, model.bones.keys.toList())
                        upstream.process(0.0); upstream.process(1.0)
                        val times = if (allowNaturalistExpressions) listOf(0f, 0.017f, 0.037f, 0.11f) else listOf(0f, clip.lengthSeconds * 0.25f, clip.lengthSeconds * 0.5f, clip.lengthSeconds * 0.75f).distinct()
                        times.forEachIndexed { sample, time ->
                            if (allowNaturalistExpressions) {
                                upstream.setMolang("query.anim_time", time.toDouble())
                                upstream.setMolang("q.anim_time", time.toDouble())
                            }
                            upstream.process(1.0 + time * 20.0)
                            capture("clip-${index + 1}-sample-${sample + 1}.png", upstream, 0f, name, time)
                        }
                    }
                }
                Files.writeString(Path.of(requireNotNull(output)), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n", java.nio.file.StandardOpenOption.CREATE_NEW)
                if (cubeAuditOutput != null) {
                    require(cubeAudit.size == 136 && cubeAudit.groupBy { it["view"] }.size == 68)
                    require(boneNormalAudit.size == 136 && boneNormalAudit.groupBy { it["view"] }.size == 68)
                    val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
                    val sourceDir = repository.resolve("src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko")
                    val nativeSources = listOf(
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/SkeletalManager.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/SkeletalInstance.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/shader/LightmapSkeletalShader.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/system/base/buffer/vertex/VertexBuffer.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/system/opengl/buffer/vertex/OpenGlVertexBuffer.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/util/mesh/Mesh.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/models/loader/SkeletalLoader.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalQuadConsumer.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/AbstractSkeletalMeshBuilder.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalMesh.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/model/elements/SkeletalFace.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/model/SkeletalModel.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/baked/SkeletalBakeContext.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/baked/BakedSkeletalModel.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/TransformInstance.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLocalPositionDraw.kt",
                        "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoNormalMatrix.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/NeutralAnimationManager.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/SkeletalRotationMath.kt",
                        "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/binding/SkeletalModelBinder.kt",
                        "src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationEvaluator.kt",
                        "src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationController.kt",
                        "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibControllerApi.kt",
                        "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoLibParser.kt",
                        "src/main/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalContent.kt",
                    ).associateWith { digest(repository.resolve(it), "SHA-256") }
                    val result = mapOf("schema" to 1, "referenceSha256" to digest(Path.of(output), "SHA-256"),
                        "captureSourceSha256" to digest(sourceDir.resolve("GeckoUpstreamControllerTest.kt"), "SHA-256"),
                        "rendererObserverSha256" to digest(sourceDir.resolve("GeckoBakedGeometryReferenceTest.kt"), "SHA-256"),
                        "nativeSourceSha256" to nativeSources,
                        "scope" to "Reference and model-derived native cube transform stages for all scale-ladder views; diagnostic only", "cubes" to cubeAudit, "boneNormals" to boneNormalAudit, "nativeCubes" to nativeCubeAudit)
                    Files.writeString(Path.of(cubeAuditOutput), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result) + "\n", java.nio.file.StandardOpenOption.CREATE_NEW)
                }
                if (intermediateOutput != null) {
                    require(intermediate.size == 12)
                    val selectedClip = clips.toSortedMap().entries.elementAt(11)
                    val selectedTime = selectedClip.value.lengthSeconds * 0.5f
                    val binding = SkeletalModelBinder.bind(parser.attachAnimations(model, clips))
                    val ids = AtomicInteger(1)
                    val tree = BakedSkeletalTransform(0, Vec3f.EMPTY, binding.model.transforms.mapValues { it.value.bake(ids) }).instance()
                    tree.reset()
                    val pose = SkeletalAnimationEvaluator.evaluate(selectedClip.value, selectedTime)
                    pose.apply(tree.index(), SkeletalContentFormat.GECKOLIB)
                    val arm = tree.children.getValue("root").children.getValue("arm")
                    val armPose = pose.bones.getValue("arm")
                    @Suppress("UNCHECKED_CAST")
                    val stages = intermediate[6]["boneStages"] as Map<String, Any>
                    @Suppress("UNCHECKED_CAST")
                    val parent = stages["parentMatrixColumnMajor"] as List<Float>
                    val sequential = MMat4f().apply {
                        for (column in 0..3) for (row in 0..3) this[row, column] = parent[column * 4 + row] * if (column == 0 || column == 2) -1f else 1f
                        translateAssign(Vec3f(armPose.translation.x, armPose.translation.y, -armPose.translation.z) / 16f)
                        translateAssign(arm.pivot)
                        rotateGeckoExact(arm.baseRotation + Vec3f(armPose.rotation.x, -armPose.rotation.y, -armPose.rotation.z).rad)
                        scaleAssign(Vec3f(arm.baseScale.x * armPose.scale.x, arm.baseScale.y * armPose.scale.y, arm.baseScale.z * armPose.scale.z))
                        translateAssign(arm.nPivot)
                    }
                    tree.transform(MMat4f().apply { clearAssign(); rotateSkeletalQuaternionExact(Vec3f.EMPTY) }.unsafe)
                    val rootBone = tree.children.getValue("root")
                    val rootElement = binding.model.elements.getValue("root")
                    val armElement = rootElement.children.getValue("arm")
                    val cubes = listOf(rootElement.children.getValue("cube_0"), armElement.children.getValue("cube_0"))
                    val boneMatrices = listOf(rootBone.matrix.unsafe, sequential.unsafe)
                    val combinedControls = cubes.mapIndexed { index, cube ->
                        val rotation = requireNotNull(cube.rotation)
                        val pivot = requireNotNull(rotation.origin) / 16f
                        val angles = -rotation.value.rad
                        val matrix = MMat4f().apply { set(boneMatrices[index]) }
                        fun snapshot(): List<Float> = matrix._0.array.mapIndexed { i, value -> value * if (i / 4 == 0 || i / 4 == 2) -1f else 1f }
                        val stages = linkedMapOf<String, Any>("before" to snapshot())
                        matrix.translateAssign(pivot); stages["afterPivot"] = snapshot()
                        // Face baking's vector Y convention is opposite the matrix convention.
                        matrix.rotateGeckoExact(Vec3f(angles.x, -angles.y, angles.z)); stages["afterRotation"] = snapshot()
                        val reassociated = FloatArray(4) { row ->
                            val z = matrix[row, 2] * -pivot.z + matrix[row, 3]
                            val y = matrix[row, 1] * -pivot.y + z
                            matrix[row, 0] * -pivot.x + y
                        }
                        matrix.translateAssign(-pivot); stages["afterAway"] = snapshot()
                        val ordinary = snapshot()
                        for (row in 0..3) matrix[row, 3] = reassociated[row]
                        mapOf("firstReferenceQuad" to index * 6, "quadCount" to 6, "matrixColumnMajor" to ordinary,
                            "reassociatedMatrixColumnMajor" to snapshot(), "cubeStages" to stages)
                    }
                    val sourceDir = Path.of(requireNotNull(System.getProperty("gecko.repository"))).resolve("src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko")
                    val result = mapOf("schema" to 1, "view" to "clip-12-sample-3.png", "referenceSha256" to digest(Path.of(output), "SHA-256"),
                        "captureSourceSha256" to digest(sourceDir.resolve("GeckoUpstreamControllerTest.kt"), "SHA-256"),
                        "rendererObserverSha256" to digest(sourceDir.resolve("GeckoBakedGeometryReferenceTest.kt"), "SHA-256"),
                        "nativeSequentialControl" to mapOf("bone" to "arm", "clip" to selectedClip.key, "seconds" to selectedTime,
                            "matrixColumnMajor" to sequential._0.array.toList()),
                        "nativeCombinedCubeControls" to combinedControls,
                        "scope" to "GeckoLib renderer interface inputs immediately before quad emission; diagnostic only", "faces" to intermediate)
                    Files.writeString(Path.of(intermediateOutput), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result) + "\n", java.nio.file.StandardOpenOption.CREATE_NEW)
                }
            }
        } finally { Files.deleteIfExists(embedded) }
    }

    /** Verify speed changes against the actual controller after aligning its startup epoch. */
    protected fun worldTimingTraceCases(useAbsoluteClock: Boolean): List<org.junit.jupiter.api.DynamicTest> {
        val bytes = requireNotNull(javaClass.classLoader.getResourceAsStream("geckolib/world-loop-timing-traces.json")).use { it.readBytes() }
        val root = Jackson.MAPPER.readTree(bytes)
        require(root["schema"].asInt() == 1 && root["traces"].size() == 2)
        return root["traces"].map { trace -> dynamicTest(trace["name"].asText()) {
            withControllers { upstream, local, _ ->
                var previous: Double? = null
                var compared = 0
                val differences = mutableListOf<String>()
                for (sample in trace["samples"]) {
                    val tick = sample[0].asDouble(); val offset = sample[1].asDouble(); val state = sample[2].asText()
                    val entityClock = GeckoLibAnimationState.entityAnimationClockTicks(sample[3].asInt(), sample[4].floatValue())
                    assertEquals(tick, entityClock, 0.0, "entity age and partial tick at $tick")
                    val delta = previous?.let { (tick - it) / 20.0 } ?: 0.0
                    require(delta >= 0.0)
                    if (previous == null || tick > requireNotNull(previous)) {
                        upstream.process(tick)
                        val frameDelta = delta.seconds.inWholeNanoseconds / 1_000_000_000.0f
                        val pose = local.update(frameDelta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = if (useAbsoluteClock) entityClock else null))
                        if (state == "RUNNING") {
                            assertEquals(offset, upstream.tickOffset(), 0.000001, "reference epoch at tick $tick")
                            val values = listOf(
                                upstream.boneValue("root", "getRotY") to (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat(),
                                upstream.boneValue("arm", "getRotX") to (-pose.bones.getValue("arm").rotation.x * Math.PI / 180.0).toFloat(),
                                upstream.boneValue("arm", "getPosY") to pose.bones.getValue("arm").translation.y,
                                upstream.boneValue("arm", "getScaleX") to pose.bones.getValue("arm").scale.x,
                            )
                            if (values.any { kotlin.math.abs(it.first - it.second) > 0.0001f } && differences.size < 5) differences += "tick $tick: $values"
                            compared++
                            if (useAbsoluteClock && compared == 50) assertEquals(1, local.restore(local.snapshot()), "restore absolute clock")
                        }
                    }
                    previous = tick
                }
                assertTrue(compared >= 100, "world trace must exercise enough samples")
                if (useAbsoluteClock) assertTrue(differences.isEmpty(), differences.joinToString("; "))
                else assertTrue(differences.isNotEmpty(), "The delta-clock negative control must reproduce the captured mismatch")
            }
        } }
    }

    protected data class EventRun(val upstream: List<String>, val local: List<String>, val differences: List<String>)

    protected fun collectEvents(upstream: Upstream, local: GeckoLibControllerSet): EventRun {
        val localEvents = mutableListOf<String>()
        local.eventConsumer = { _, event -> localEvents += describe(event) }
        val differences = mutableListOf<String>()
        val allUpstream = mutableListOf<String>()
        val allLocal = mutableListOf<String>()
        for (tick in (0..80).map(Int::toDouble)) {
            localEvents.clear()
            upstream.events.clear()
            observe(upstream, local, tick)
            allUpstream += upstream.events
            allLocal += localEvents
            if (upstream.events != localEvents) differences += "tick $tick: upstream=${upstream.events} local=$localEvents"
        }
        return EventRun(allUpstream, allLocal, differences)
    }

    protected fun describe(event: SkeletalAnimationEvent) = when (event.type) {
        SkeletalAnimationEventType.SOUND -> "SOUND:${event.payload}"
        SkeletalAnimationEventType.PARTICLE -> "PARTICLE:${event.payload}:${event.locator.orEmpty()}:${event.preEffectScript.orEmpty()}"
        SkeletalAnimationEventType.CUSTOM_INSTRUCTION -> "CUSTOM:${event.payload}"
    }

    protected data class Cadence(val ticks: List<Double>, val speed: Double = 1.0, val transitionTicks: Int = 0)

    protected data class State(val triggered: Boolean, val clip: String?)

    protected fun step(upstream: Upstream, local: GeckoLibControllerSet, tick: Double) {
        val (reference, actual) = observe(upstream, local, tick)
        assertEquals(reference, actual, "controller state at tick $tick")
    }

    protected fun observe(upstream: Upstream, local: GeckoLibControllerSet, tick: Double): Pair<State, State> {
        val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
        require(delta >= 0f)
        upstream.process(tick)
        local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat()))
        return State(upstream.triggered(), upstream.current()) to State(local.isPlayingTriggeredAnimation("main"), local.current("main"))
    }

    protected fun withControllers(speed: Double = 1.0, transitionTicks: Int = 0, events: Boolean = false, reverseEvents: Boolean = false, speedHandler: (() -> Double)? = null, predicateEnabled: (() -> Boolean)? = null, twoStage: Boolean = false, firstStageOnce: Boolean = true, waitTicks: Int = 0, secondWaitTicks: Int = 0, boneResetTicks: Double? = null, secondController: Boolean = false, reverseControllers: Boolean = false, overlayClip: String = UPSTREAM_TRIGGER, removeOverlayClipOnReplacement: Boolean = false, localFactorySink: (((Boolean) -> GeckoLibControllerSet) -> Unit)? = null, editFixture: (ByteArray) -> ByteArray = { it }, test: (Upstream, GeckoLibControllerSet, AtomicInteger) -> Unit) {
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        val fixture = System.getProperty("gecko.fixtureAnimation")
        val geometry = System.getProperty("gecko.fixtureGeometry")
        assumeTrue(values.none { it == null } && fixture != null && geometry != null, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.forEachIndexed { index, path -> assertEquals(UPSTREAM_HASHES[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val fixtureBytes = Files.readAllBytes(Path.of(requireNotNull(fixture)))
        val bytes = editFixture(if (events) eventFixture(fixtureBytes, reverseEvents) else fixtureBytes)
        val localClips = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream())
        val calls = AtomicInteger()
        val wave = if (twoStage) {
            val queue = if (firstStageOnce) GeckoLibRawAnimation.begin().then(UPSTREAM_WAVE, GeckoLibRawLoopType.PLAY_ONCE)
                else GeckoLibRawAnimation.begin().thenPlay(UPSTREAM_WAVE)
            if (waitTicks > 0) queue.thenWait(waitTicks)
            if (secondWaitTicks > 0) queue.thenWait(secondWaitTicks)
            queue.thenPlay(UPSTREAM_TRIGGER)
        } else GeckoLibRawAnimation.begin().thenLoop(UPSTREAM_WAVE)
        val definitions = listOf(GeckoLibControllerDefinition(
            name = "main", transitionSeconds = transitionTicks / 20.0f, triggerableAnimations = mapOf("trigger" to UPSTREAM_TRIGGER),
            predicate = GeckoLibAnimationPredicate { _, _ -> calls.incrementAndGet(); if (predicateEnabled?.invoke() != false) GeckoLibControllerDecision.PlayRaw(wave) else GeckoLibControllerDecision.Keep },
            animationSpeedHandler = GeckoLibAnimationSpeedHandler { speedHandler?.invoke() ?: speed },
        )) + if (secondController) listOf(GeckoLibControllerDefinition(
            name = "overlay", predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.PlayRaw(GeckoLibRawAnimation.begin().thenLoop(overlayClip)) },
        )) else emptyList()
        val localFactory = { keepOverlay: Boolean ->
            val selected = if (keepOverlay) definitions else definitions.filter { it.name != "overlay" }
            val selectedClips = if (!keepOverlay && removeOverlayClipOnReplacement) localClips - overlayClip else localClips
            GeckoLibControllerSet(selectedClips, if (reverseControllers) selected.reversed() else selected, boneResetTicks = boneResetTicks ?: 1.0)
        }
        localFactorySink?.invoke(localFactory)
        val local = localFactory(true)
        val embedded = Files.createTempFile("gecko-controller-mclib-", ".jar")
        try {
            ZipFile(jars.first().toFile()).use { archive ->
                val entry = requireNotNull(archive.getEntry("META-INF/jars/mclib-20.jar"))
                require(entry.size in 1..16L * 1024 * 1024)
                archive.getInputStream(entry).use { Files.write(embedded, it.readNBytes(16 * 1024 * 1024 + 1)) }
                require(Files.size(embedded) == entry.size)
            }
            URLClassLoader((jars + listOf(embedded)).map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
                test(Upstream(loader, bytes, Files.readAllBytes(Path.of(requireNotNull(geometry))), speed, transitionTicks, twoStage = twoStage, firstStageOnce = firstStageOnce, predicateEnabled = predicateEnabled, waitTicks = waitTicks, secondWaitTicks = secondWaitTicks, boneResetTicks = boneResetTicks, secondController = secondController, reverseControllers = reverseControllers, overlayClip = overlayClip), local, calls)
            }
        } finally {
            Files.deleteIfExists(embedded)
        }
    }

    /** Synthetic event additions are applied identically to both parsers. */
    protected fun eventFixture(bytes: ByteArray, reverseEvents: Boolean): ByteArray {
        val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
        val clip = root["animations"][UPSTREAM_WAVE] as ObjectNode
        clip.putObject("sound_effects").putObject(if (reverseEvents) "0.75" else "0.25").put("effect", "test:step")
        clip.putObject("particle_effects").putObject("0.5").apply {
            put("effect", "test:dust"); put("locator", "foot"); put("pre_effect_script", "variable.alpha = 1;")
        }
        clip.putObject("timeline").put(if (reverseEvents) "0.25" else "0.75", "instruction.one")
        return Jackson.MAPPER.writeValueAsBytes(root)
    }

    protected class Upstream(private val loader: ClassLoader, fixture: ByteArray, geometry: ByteArray, speed: Double, transitionTicks: Int, waveName: String = UPSTREAM_WAVE, boneNames: List<String> = listOf("root", "arm"), twoStage: Boolean = false, firstStageOnce: Boolean = true, predicateEnabled: (() -> Boolean)? = null, waitTicks: Int = 0, respectClipLoop: Boolean = false, secondWaitTicks: Int = 0, boneResetTicks: Double? = null, secondController: Boolean = false, reverseControllers: Boolean = false, overlayClip: String = UPSTREAM_TRIGGER) {
        private val controller: Any
        private val state: Any
        private val model: Any
        private val process: java.lang.reflect.Method
        private val processor: Any
        private val manager: Any
        private val animatable: Any
        private val bones: Map<String, Any>
        val rootNames: List<String>
        var lastTick = 0.0
            private set
        var handlerCalls = 0
            private set
        val events = mutableListOf<String>()

        init {
            val gson = loader.loadClass("software.bernie.geckolib.util.JsonUtil").getField("GEO_GSON").get(null)
            val bakedType = loader.loadClass("software.bernie.geckolib.loading.object.BakedAnimations")
            val json = Jackson.MAPPER.readTree(fixture)["animations"].toString()
            val baked = gson.javaClass.getMethod("fromJson", String::class.java, Class::class.java).invoke(gson, json, bakedType)
            val clips = bakedType.getMethod("animations").invoke(baked) as Map<*, *>
            val animatableType = loader.loadClass("software.bernie.geckolib.core.animatable.GeoAnimatable")
            animatable = proxy(animatableType, if (boneResetTicks == null) emptySet() else setOf("getBoneResetTime")) { method, _ ->
                when (method.name) { "getBoneResetTime" -> requireNotNull(boneResetTicks); "getTick" -> 0.0; "registerControllers" -> null; else -> error("Unexpected animatable method ${method.name}") }
            }
            val modelType = loader.loadClass("software.bernie.geckolib.core.animatable.model.CoreGeoModel")
            var processorRef: Any? = null
            model = proxy(modelType) { method, args ->
                when (method.name) {
                    "getAnimationProcessor" -> requireNotNull(processorRef)
                    "getAnimation" -> clips[requireNotNull(args)[1]]
                    else -> error("Unexpected model method ${method.name}")
                }
            }
            val processorType = loader.loadClass("software.bernie.geckolib.core.animation.AnimationProcessor")
            processor = processorType.getConstructor(modelType).newInstance(model)
            processorRef = processor
            val geometryType = loader.loadClass("software.bernie.geckolib.loading.json.raw.Model")
            val parsed = gson.javaClass.getMethod("fromJson", String::class.java, Class::class.java)
                .invoke(gson, geometry.toString(Charsets.UTF_8), geometryType)
            val treeType = loader.loadClass("software.bernie.geckolib.loading.object.GeometryTree")
            val tree = treeType.getMethod("fromModel", geometryType).invoke(null, parsed)
            val factoryType = loader.loadClass("software.bernie.geckolib.loading.object.BakedModelFactory")
            val bakedModel = factoryType.getMethod("constructGeoModel", treeType).invoke(factoryType.getField("DEFAULT_FACTORY").get(null), tree)
            rootNames = (bakedModel.javaClass.getMethod("topLevelBones").invoke(bakedModel) as List<*>).map { bone ->
                requireNotNull(bone).javaClass.getMethod("getName").invoke(bone) as String
            }
            val boneType = loader.loadClass("software.bernie.geckolib.core.animatable.model.CoreGeoBone")
            bones = boneNames.associateWith { name ->
                (bakedModel.javaClass.getMethod("getBone", String::class.java).invoke(bakedModel, name) as java.util.Optional<*>).orElseThrow()
            }
            for (bone in bones.values) processorType.getMethod("registerGeoBone", boneType).invoke(processor, bone)
            val rawType = loader.loadClass("software.bernie.geckolib.core.animation.RawAnimation")
            fun raw(method: String, clip: String): Any {
                val raw = rawType.getMethod("begin").invoke(null)
                return rawType.getMethod(method, String::class.java).invoke(raw, clip)
            }
            val wave = if (twoStage) {
                val queue = rawType.getMethod("begin").invoke(null)
                val loopType = loader.loadClass("software.bernie.geckolib.core.animation.Animation\$LoopType")
                if (firstStageOnce) rawType.getMethod("then", String::class.java, loopType).invoke(queue, waveName, loopType.getField("PLAY_ONCE").get(null))
                else rawType.getMethod("thenPlay", String::class.java).invoke(queue, waveName)
                if (waitTicks > 0) rawType.getMethod("thenWait", Int::class.javaPrimitiveType).invoke(queue, waitTicks)
                if (secondWaitTicks > 0) rawType.getMethod("thenWait", Int::class.javaPrimitiveType).invoke(queue, secondWaitTicks)
                rawType.getMethod("thenPlay", String::class.java).invoke(queue, UPSTREAM_TRIGGER)
                queue
            } else raw(if (respectClipLoop) "thenPlay" else "thenLoop", waveName)
            val trigger = raw("thenPlay", UPSTREAM_TRIGGER)
            val handlerType = loader.loadClass("software.bernie.geckolib.core.animation.AnimationController\$AnimationStateHandler")
            val handler = proxy(handlerType) { method, args ->
                check(method.name == "handle")
                handlerCalls++
                val input = requireNotNull(requireNotNull(args)[0])
                if (predicateEnabled?.invoke() != false) input.javaClass.getMethod("setAndContinue", rawType).invoke(input, wave)
                else loader.loadClass("software.bernie.geckolib.core.object.PlayState").getField("CONTINUE").get(null)
            }
            val controllerType = loader.loadClass("software.bernie.geckolib.core.animation.AnimationController")
            controller = controllerType.getConstructor(animatableType, String::class.java, Int::class.javaPrimitiveType, handlerType)
                .newInstance(animatable, "main", transitionTicks, handler)
            controllerType.getMethod("triggerableAnim", String::class.java, rawType).invoke(controller, "trigger", trigger)
            controllerType.getMethod("setAnimationSpeed", Double::class.javaPrimitiveType).invoke(controller, speed)
            for ((kind, handlerName, setter, getter) in listOf(
                listOf("SOUND", "SoundKeyframeHandler", "setSoundKeyframeHandler", "getSound"),
                listOf("PARTICLE", "ParticleKeyframeHandler", "setParticleKeyframeHandler", "getEffect"),
                listOf("CUSTOM", "CustomKeyframeHandler", "setCustomInstructionKeyframeHandler", "getInstructions"),
            )) {
                val type = loader.loadClass("software.bernie.geckolib.core.animation.AnimationController\$$handlerName")
                val callback = proxy(type) { method, args ->
                    check(method.name == "handle")
                    val event = requireNotNull(requireNotNull(args)[0])
                    val data = event.javaClass.getMethod("getKeyframeData").invoke(event)
                    val payload = data.javaClass.getMethod(getter).invoke(data) as String
                    val extra = if (kind == "PARTICLE") {
                        ":${data.javaClass.getMethod("getLocator").invoke(data)}:${data.javaClass.getMethod("script").invoke(data)}"
                    } else ""
                    events += "$kind:$payload$extra"
                    null
                }
                controllerType.getMethod(setter, type).invoke(controller, callback)
            }
            val stateType = loader.loadClass("software.bernie.geckolib.core.animation.AnimationState")
            state = stateType.getConstructor(animatableType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
                .newInstance(animatable, 0f, 0f, 0f, false)
            stateType.getMethod("withController", controllerType).invoke(state, controller)
            val managerType = loader.loadClass("software.bernie.geckolib.core.animation.AnimatableManager")
            manager = managerType.getConstructor(animatableType).newInstance(animatable)
            if (!reverseControllers) managerType.getMethod("addController", controllerType).invoke(manager, controller)
            if (secondController) {
                val overlayAnimation = raw("thenLoop", overlayClip)
                val overlayHandler = proxy(handlerType) { method, args ->
                    check(method.name == "handle")
                    requireNotNull(requireNotNull(args)[0]).javaClass.getMethod("setAndContinue", rawType).invoke(args[0], overlayAnimation)
                }
                val overlay = controllerType.getConstructor(animatableType, String::class.java, Int::class.javaPrimitiveType, handlerType)
                    .newInstance(animatable, "overlay", 0, overlayHandler)
                managerType.getMethod("addController", controllerType).invoke(manager, overlay)
            }
            if (reverseControllers) managerType.getMethod("addController", controllerType).invoke(manager, controller)
            process = processorType.getMethod("tickAnimation", animatableType, modelType, managerType, Double::class.javaPrimitiveType, stateType, Boolean::class.javaPrimitiveType)
        }

        fun process(tick: Double) {
            process.invoke(processor, animatable, model, manager, tick, state, true)
            lastTick = tick
        }

        fun controllerOrder(): List<String> = (manager.javaClass.getMethod("getAnimationControllers").invoke(manager) as Map<*, *>).keys.map { it as String }
        fun removeController(name: String) { manager.javaClass.getMethod("removeController", String::class.java).invoke(manager, name) }

        fun setSpeed(speed: Double) {
            controller.javaClass.getMethod("setAnimationSpeed", Double::class.javaPrimitiveType).invoke(controller, speed)
        }

        fun setReferenceLifetime(ticks: Double) {
            val model = loader.loadClass("software.bernie.geckolib.model.GeoModel")
            val method = model.getDeclaredMethod("lambda\$applyMolangQueries\$0", Double::class.javaPrimitiveType)
            method.isAccessible = true
            setMolang("query.life_time", method.invoke(null, ticks) as Double)
        }

        fun setMolang(name: String, value: Double) {
            val type = loader.loadClass("software.bernie.geckolib.core.molang.MolangParser")
            val parser = type.getField("INSTANCE").get(null)
            type.getMethod("setValue", String::class.java, java.util.function.DoubleSupplier::class.java)
                .invoke(parser, name, java.util.function.DoubleSupplier { value })
        }

        fun bone(name: String): Any = bones.getValue(name)

        fun boneValue(name: String, method: String): Float = bones.getValue(name).let { bone ->
            bone.javaClass.getMethod(method).invoke(bone) as Float
        }

        fun tickOffset(): Double = controller.javaClass.getDeclaredField("tickOffset").also { it.isAccessible = true }.getDouble(controller)
        fun diagnostics(): Map<String, Any?> {
            val type = controller.javaClass
            fun field(name: String): Any? = type.getDeclaredField(name).also { it.isAccessible = true }.get(controller)
            val snapshots = manager.javaClass.getMethod("getBoneSnapshotCollection").invoke(manager) as Map<*, *>
            val root = snapshots["root"]
            fun snapshotValue(name: String): Any? = root?.javaClass?.getMethod(name)?.invoke(root)
            return mapOf("state" to type.getMethod("getAnimationState").invoke(controller).toString(),
                "finished" to type.getMethod("hasAnimationFinished").invoke(controller),
                "queueSize" to (field("animationQueue") as? java.util.Queue<*>)?.size,
                "tickOffset" to field("tickOffset"), "lastPollTime" to field("lastPollTime"),
                "justStartedTransition" to field("justStartedTransition"), "justStopped" to field("justStopped"),
                "boneResetTime" to animatable.javaClass.getMethod("getBoneResetTime").invoke(animatable),
                "managerLastUpdate" to manager.javaClass.getMethod("getLastUpdateTime").invoke(manager),
                "rootSnapshotRotation" to listOf(snapshotValue("getRotX"), snapshotValue("getRotY"), snapshotValue("getRotZ")),
                "rootRotationInProgress" to snapshotValue("isRotAnimInProgress"),
                "rootRotationResetTick" to snapshotValue("getLastResetRotationTick"))
        }
        fun trigger(name: String) = controller.javaClass.getMethod("tryTriggerAnimation", String::class.java).invoke(controller, name) as Boolean
        fun triggered() = controller.javaClass.getMethod("isPlayingTriggeredAnimation").invoke(controller) as Boolean
        fun current(): String? {
            if (controller.javaClass.getMethod("getAnimationState").invoke(controller).toString() == "STOPPED") return null
            val stage = controller.javaClass.getMethod("getCurrentAnimation").invoke(controller) ?: return null
            val animation = stage.javaClass.getMethod("animation").invoke(stage)
            return animation.javaClass.getMethod("name").invoke(animation) as String
        }

        private fun proxy(type: Class<*>, overrideDefaults: Set<String> = emptySet(), handler: (java.lang.reflect.Method, Array<out Any?>?) -> Any?): Any =
            Proxy.newProxyInstance(loader, arrayOf(type)) { instance, method, args ->
                if (method.isDefault && method.name !in overrideDefaults) InvocationHandler.invokeDefault(instance, method, *(args ?: emptyArray())) else handler(method, args)
            }
    }

    protected fun digest(path: Path, algorithm: String): String {
        require(Files.isRegularFile(path) && Files.size(path) in 1..256L * 1024 * 1024)
        val hash = MessageDigest.getInstance(algorithm)
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                hash.update(buffer, 0, read)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }



}

internal const val UPSTREAM_WAVE = "animation.fixture.wave"
        internal const val UPSTREAM_TRIGGER = "animation.fixture.trigger"
        internal val UPSTREAM_HASHES = listOf(
            "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568",
            "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21",
            "6e38e9fc5404be7e45189aa14ca6058bc85df20d6760a212b6d48e666abf0fef",
            "82f528cf718c7a3c2f30fc5bc784e3c6a0a10b17605dadb9e16c82ede11e6064",
            "6e64f328765bd7dc70eb66341e02f5d84cff978c19bebff38c774b8a22e77538",
            "cac9f22f83a7aa33eebda73c16ff5261e3cb4911b6bafcf4c79ea486099d0c9a",
            "bc65dea7cfd9e4dacf8419d8af0e741655857d27885bb35d943d7187fc3a8fce",
            "b5543ee08d062d551cf0a5c9bc0fb70588b0382079029ba48941fa9c9be8a5d4",
            "c1756eaf0685da94142bacc84309bb7ccddf65e004638c3299ab645710b5938c",
        )
