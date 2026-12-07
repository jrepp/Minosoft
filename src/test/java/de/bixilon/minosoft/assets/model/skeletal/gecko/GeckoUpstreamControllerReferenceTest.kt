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
class GeckoUpstreamControllerReferenceTest : GeckoUpstreamControllerTestBase() {
    @Test
    fun `identical position matrices can retain different reference normal histories`() {
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null }, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.forEachIndexed { index, path -> assertEquals(UPSTREAM_HASHES[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
            val stackType = loader.loadClass("net.minecraft.class_4587")
            val entryType = loader.loadClass("net.minecraft.class_4587\$class_4665")
            val scale = stackType.getMethod("method_22905", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            val peek = stackType.getMethod("method_23760")
            fun capture(steps: List<List<Float>>): Pair<List<Float>, List<Float>> {
                val stack = stackType.getConstructor().newInstance()
                steps.forEach { scale.invoke(stack, it[0], it[1], it[2]) }
                val entry = peek.invoke(stack)
                fun components(matrix: Any, size: Int): List<Float> {
                    val get = matrix.javaClass.getMethod("get", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                    return (0 until size).flatMap { column -> (0 until size).map { row -> get.invoke(matrix, column, row) as Float } }
                }
                return components(entryType.getMethod("method_23761").invoke(entry), 4) to
                    components(entryType.getMethod("method_23762").invoke(entry), 3)
            }
            val identity = capture(emptyList())
            val positive = capture(listOf(listOf(2f, 4f, .5f), listOf(.5f, .25f, 2f)))
            val reflected = capture(listOf(listOf(-1f, 2f, .5f), listOf(-1f, .5f, 2f)))
            assertEquals(identity.first, positive.first)
            assertTrue(identity.first.zip(reflected.first).all { (a, b) -> a == b }, "Position matrices must be numerically equal, including signed zero")
            assertTrue(identity.second.zip(positive.second).all { (a, b) -> kotlin.math.abs(a - b) < .00001f })
            assertTrue(reflected.second.any { !it.isFinite() }, "Two reflections must exercise the observed non-finite normal history")
        }
    }

    @Test
    fun `positive determinant normal scale factors agree across broad finite inputs`() {
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null }, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.forEachIndexed { index, path -> assertEquals(UPSTREAM_HASHES[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val magnitudes = listOf(.000001f, .0001f, .001f, .01f, .1f, 1f, 2f, 10f, 100f, 10000f, 1000000f)
        val signs = listOf(floatArrayOf(1f,1f,1f), floatArrayOf(-1f,-1f,1f), floatArrayOf(-1f,1f,-1f), floatArrayOf(1f,-1f,-1f))
        var checked = 0; var maxRelativeError = 0.0; var largest = ""; var packedDifferences = 0; val packedExamples = mutableListOf<String>()
        val observations = mutableListOf<Map<String, Any>>()
        URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
            val stackType = loader.loadClass("net.minecraft.class_4587")
            val scale = stackType.getMethod("method_22905", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            val peek = stackType.getMethod("method_23760")
            val inputs = mutableListOf<Vec3f>()
            for (x in magnitudes) for (y in magnitudes) for (z in magnitudes) for (sign in signs)
                inputs += Vec3f(x * sign[0], y * sign[1], z * sign[2])
            // Probe both sides of every nontrivial signed-normal byte boundary.
            for (level in 1..126) {
                val center = Math.pow(127.0 / level, 1.5).toFloat()
                val lower = Math.nextDown(center); val upper = Math.nextUp(center)
                for (x in listOf(Math.nextDown(lower), lower, center, upper, Math.nextUp(upper))) for (sign in signs)
                    inputs += Vec3f(x * sign[0], sign[1], sign[2])
            }
            var seed = 0x5eed1234
            fun randomMagnitude(): Float {
                seed = seed * 1664525 + 1013904223
                val exponent = 107 + ((seed ushr 24) % 41)
                seed = seed * 1664525 + 1013904223
                return Float.fromBits((exponent shl 23) or (seed and 0x7fffff))
            }
            repeat(2048) {
                val x = randomMagnitude(); val y = randomMagnitude(); val z = randomMagnitude()
                for (sign in signs) inputs += Vec3f(x * sign[0], y * sign[1], z * sign[2])
            }
            require(inputs.size == 16036 && inputs.toSet().size == inputs.size)
            for (input in inputs) {
                val actual = requireNotNull(geckoNormalScaleFactors(input))
                val stack = stackType.getConstructor().newInstance()
                scale.invoke(stack, input.x, input.y, input.z)
                val entry = peek.invoke(stack); val matrix = entry.javaClass.getMethod("method_23762").invoke(entry)
                val data = FloatArray(9); matrix.javaClass.getMethod("get", FloatArray::class.java).invoke(matrix, data)
                for (axis in 0..2) {
                    val expected = data[axis * 4]
                    assertTrue(expected.isFinite() && actual[axis].isFinite(), "Non-finite scale factor for $input")
                    val relativeError = kotlin.math.abs(actual[axis].toDouble() - expected.toDouble()) / maxOf(kotlin.math.abs(expected.toDouble()), 1e-30)
                    if (relativeError > maxRelativeError) { maxRelativeError = relativeError; largest = "$input axis $axis" }
                    assertTrue(relativeError < .00002, "Scale factor differs at $input axis $axis: native=${actual[axis]} reference=$expected")
                    val actualByte = (actual[axis].coerceIn(-1f, 1f) * 127f).toInt()
                    val expectedByte = (expected.coerceIn(-1f, 1f) * 127f).toInt()
                    if (actualByte != expectedByte) {
                        packedDifferences++
                        if (packedExamples.size < 8) packedExamples += "$input axis $axis: native=$actualByte(${actual[axis]}) reference=$expectedByte($expected)"
                    }
                }
                observations += mapOf("scale" to listOf(input.x,input.y,input.z), "native" to actual.toList(), "reference" to listOf(data[0],data[4],data[8]))
                checked++
            }
        }
        System.getProperty("gecko.normalScaleRangeOutput")?.let { path ->
            val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
            val result = mapOf("schema" to 1, "geckoSha512" to UPSTREAM_HASHES[0], "minecraftSha256" to UPSTREAM_HASHES[1],
                "testSourceSha256" to digest(repository.resolve("src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerTest.kt"), "SHA-256"),
                "nativeSourceSha256" to digest(repository.resolve("src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt"), "SHA-256"),
                "observations" to observations)
            Files.writeString(Path.of(path), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result) + "\n", java.nio.file.StandardOpenOption.CREATE_NEW)
        }
        assertEquals(16036, checked)
        println("Native positive-determinant normal scale: $checked inputs, max relative error $maxRelativeError at $largest, $packedDifferences packed-axis differences; not reflected or zero parity")
        assertEquals(0, packedDifferences, "Packed normal scale differences across $checked inputs: ${packedExamples.joinToString()}")
    }

    @Test
    fun `reflected and zero normal scale factors match reference bits`() {
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null }, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.forEachIndexed { index, path -> assertEquals(UPSTREAM_HASHES[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val magnitudes = listOf(.000001f, .0001f, .001f, .01f, .1f, 1f, 2f, 10f, 100f, 10000f, 1000000f)
        val signs = listOf(floatArrayOf(-1f,1f,1f), floatArrayOf(1f,-1f,1f), floatArrayOf(1f,1f,-1f), floatArrayOf(-1f,-1f,-1f))
        val inputs = mutableListOf<Vec3f>()
        for (x in magnitudes) for (y in magnitudes) for (z in magnitudes) for (sign in signs)
            inputs += Vec3f(x*sign[0], y*sign[1], z*sign[2])
        for (level in 1..126) {
            val center = Math.pow(127.0 / level, 1.5).toFloat(); val lower = Math.nextDown(center); val upper = Math.nextUp(center)
            for (x in listOf(Math.nextDown(lower),lower,center,upper,Math.nextUp(upper))) for (sign in signs)
                inputs += Vec3f(x*sign[0],sign[1],sign[2])
        }
        var seed = 0x5eed1234
        fun randomMagnitude(): Float {
            seed = seed * 1664525 + 1013904223; val exponent = 107 + ((seed ushr 24) % 41)
            seed = seed * 1664525 + 1013904223; return Float.fromBits((exponent shl 23) or (seed and 0x7fffff))
        }
        repeat(2048) {
            val x=randomMagnitude(); val y=randomMagnitude(); val z=randomMagnitude()
            for (sign in signs) inputs += Vec3f(x*sign[0],y*sign[1],z*sign[2])
        }
        val nonzero = listOf(.001f,.1f,1f,2f,1000f)
        for (axis in 0..2) for (a in nonzero) for (b in nonzero) for (negativeZero in listOf(false,true)) for (aSign in listOf(1f,-1f)) for (bSign in listOf(1f,-1f)) {
            val components = floatArrayOf(a*aSign,b*bSign,if (negativeZero) -0f else 0f)
            val rotated = FloatArray(3); rotated[axis]=components[2]; rotated[(axis+1)%3]=components[0]; rotated[(axis+2)%3]=components[1]
            inputs += Vec3f(rotated[0],rotated[1],rotated[2])
        }
        for (x in listOf(0f,-0f)) for (y in listOf(0f,-0f)) for (z in listOf(0f,-0f)) inputs += Vec3f(x,y,z)
        for (extreme in listOf(Float.MIN_VALUE, java.lang.Float.MIN_NORMAL, Float.MAX_VALUE)) for (axis in 0..2)
            for (extremeSign in listOf(1f,-1f)) for (other in listOf(1f,-1f,0f,-0f)) {
                val components = floatArrayOf(other,other,other); components[axis]=extreme*extremeSign
                inputs += Vec3f(components[0],components[1],components[2])
            }
        require(inputs.size == 16716)
        require(inputs.map { listOf(it.x.toRawBits(),it.y.toRawBits(),it.z.toRawBits()) }.toSet().size == inputs.size)
        var disagreements = 0; val examples=mutableListOf<String>()
        URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
            val stackType = loader.loadClass("net.minecraft.class_4587")
            val scale = stackType.getMethod("method_22905", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            val peek = stackType.getMethod("method_23760")
            for (input in inputs) {
                val actual=requireNotNull(geckoNormalScaleFactors(input)); val stack=stackType.getConstructor().newInstance()
                scale.invoke(stack,input.x,input.y,input.z)
                val entry=peek.invoke(stack); val matrix=entry.javaClass.getMethod("method_23762").invoke(entry)
                val data=FloatArray(9); matrix.javaClass.getMethod("get",FloatArray::class.java).invoke(matrix,data)
                for (axis in 0..2) {
                    val reference=data[axis*4]
                    if (actual[axis].toBits()!=reference.toBits()) {
                        disagreements++
                        if (examples.size<8) examples += "$input axis $axis: native=${actual[axis]} reference=$reference"
                    }
                }
            }
        }
        println("Reflected and zero scale: ${inputs.size} inputs, $disagreements raw-factor bit differences")
        assertEquals(0,disagreements,"Reflected or zero factor differences: ${examples.joinToString()}")
    }

    @Test
    fun `loop and active triggered clip agree before completion`() = withControllers { upstream, local, _ ->
        assertEquals(upstream.trigger("missing"), local.trigger("main", "missing"))
        for (tick in listOf(0.0, 0.001, 1.0, 10.0, 20.0, 40.0)) step(upstream, local, tick)
        assertEquals(upstream.trigger("trigger"), local.trigger("main", "trigger"))
        for (tick in listOf(40.0, 41.0, 45.0, 50.0, 59.0)) step(upstream, local, tick)
    }

    @Test
    fun `trigger completion and loop resumption agree with upstream`() = withControllers { upstream, local, _ ->
        for (tick in listOf(0.0, 0.001, 10.0, 40.0)) step(upstream, local, tick)
        assertEquals(upstream.trigger("trigger"), local.trigger("main", "trigger"))
        val differences = mutableListOf<String>()
        for (tick in listOf(40.0, 41.0, 59.0, 60.0, 60.001, 61.0, 62.0, 63.0)) {
            val observed = observe(upstream, local, tick)
            if (observed.first != observed.second) differences += "tick $tick: upstream=${observed.first} local=${observed.second}"
        }
        assertTrue(differences.isEmpty(), differences.joinToString("; "))
    }

    @Test
    fun `completed trigger does not resume a clip unless the predicate selects it`() {
        var selectBase = true
        withControllers(predicateEnabled = { selectBase }) { upstream, local, _ ->
            for (tick in listOf(0.0, 1.0, 10.0, 40.0)) observe(upstream, local, tick)
            assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger"))
            selectBase = false
            val differences = mutableListOf<String>()
            for (tick in listOf(40.0, 41.0, 80.0, 81.0, 82.0)) {
                val (reference, actual) = observe(upstream, local, tick)
                if (tick >= 81.0) assertEquals(State(false, null), reference, "reference remains stopped without a selected clip")
                if (tick == 80.0) assertEquals(1, local.restore(local.snapshot()), "restore stopped trigger state")
                if (reference != actual) differences += "tick $tick: upstream=$reference local=$actual"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    }

    @Test
    fun `trigger suppresses the normal predicate while it is playing`() = withControllers { upstream, local, calls ->
        for (tick in listOf(0.0, 0.001, 10.0)) step(upstream, local, tick)
        assertEquals(upstream.handlerCalls, calls.get(), "predicate calls before trigger")
        assertEquals(upstream.trigger("trigger"), local.trigger("main", "trigger"))
        val beforeUpstream = upstream.handlerCalls
        val beforeLocal = calls.get()
        for (tick in listOf(10.0, 11.0, 15.0, 20.0)) step(upstream, local, tick)
        assertEquals(beforeUpstream, upstream.handlerCalls, "upstream predicate during trigger")
        assertEquals(beforeLocal, calls.get(), "local predicate during trigger")
    }

    @Test
    fun `trigger remains active before completion at double speed`() = withControllers(speed = 2.0) { upstream, local, _ ->
        for (tick in listOf(0.0, 0.001, 5.0, 10.0)) step(upstream, local, tick)
        assertEquals(upstream.trigger("trigger"), local.trigger("main", "trigger"))
        for (tick in listOf(10.0, 11.0, 14.0, 18.0)) step(upstream, local, tick)
    }

    @Test
    fun `zero speed retains the active trigger`() = withControllers(speed = 0.0) { upstream, local, _ ->
        for (tick in listOf(0.0, 1.0, 10.0)) step(upstream, local, tick)
        assertEquals(upstream.trigger("trigger"), local.trigger("main", "trigger"))
        for (tick in listOf(10.0, 11.0, 30.0, 100.0)) step(upstream, local, tick)
    }

    @Test
    fun `sampled loop bone values agree with upstream processor`() = withControllers { upstream, local, _ ->
        val differences = mutableListOf<String>()
        for (tick in listOf(0.0, 1.0, 2.0, 5.0, 10.0, 15.0, 20.0, 30.0)) {
            val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
            upstream.process(tick)
            val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat()))
            val arm = pose.bones.getValue("arm")
            val root = pose.bones.getValue("root")
            val comparisons = listOf(
                "arm.rotation.x" to (upstream.boneValue("arm", "getRotX") to (-arm.rotation.x * Math.PI / 180.0).toFloat()),
                "root.rotation.y" to (upstream.boneValue("root", "getRotY") to (-root.rotation.y * Math.PI / 180.0).toFloat()),
                "arm.position.y" to (upstream.boneValue("arm", "getPosY") to arm.translation.y),
                "arm.scale.x" to (upstream.boneValue("arm", "getScaleX") to arm.scale.x),
            )
            for ((channel, pair) in comparisons) {
                if (kotlin.math.abs(pair.first - pair.second) > 0.0001f) differences += "tick $tick $channel: upstream=${pair.first} local=${pair.second}"
            }
        }
        assertTrue(differences.isEmpty(), differences.joinToString("; "))
    }

    @TestFactory
    fun `trigger transition retains channels absent from the triggered clip`() = listOf(0, 5).map { transition -> dynamicTest("transition $transition ticks") {
      withControllers(transitionTicks = transition) { upstream, local, _ ->
        for (tick in listOf(0.0, 1.0, 11.0, 20.0)) step(upstream, local, tick)
        assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger"))
        val tick = 21.0
        upstream.process(tick)
        val pose = local.update(0.05f, GeckoLibAnimationState(1.05f))
        val root = requireNotNull(pose.bones["root"]) { "transition retains the previously animated root" }
        val arm = requireNotNull(pose.bones["arm"]) { "transition retains the triggered arm" }
        val checks = listOf(
            "root.rotation.y" to (upstream.boneValue("root", "getRotY") to (-root.rotation.y * Math.PI / 180.0).toFloat()),
            "arm.position.y" to (upstream.boneValue("arm", "getPosY") to arm.translation.y),
            "arm.scale.x" to (upstream.boneValue("arm", "getScaleX") to arm.scale.x),
            "arm.rotation.x" to (upstream.boneValue("arm", "getRotX") to (-arm.rotation.x * Math.PI / 180.0).toFloat()),
        )
        for ((name, pair) in checks) assertTrue(kotlin.math.abs(pair.first - pair.second) < 0.0001f, "$name: upstream=${pair.first} local=${pair.second}")
      }
    } }

    /** Checks the actual processor, including keyframe selection, not only EasingType.apply. */
    @Test
    fun `processor numeric keyframes preserve sampled float precision`() {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val keys = root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["scale"] as ObjectNode
            keys.removeAll()
            keys.putArray("0.0").add(1.0).add(1.0).add(1.0)
            keys.putArray("1.0").add(-1.0).add(-1.2).add(-0.8)
            keys.putArray("2.0").add(1.0).add(1.0).add(1.0)
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            val differences = mutableListOf<String>()
            upstream.process(0.0); upstream.process(1.0)
            for (time in listOf(0.0, 0.125, 0.25, 0.3, 0.5, 0.75, 0.9, 1.0, 1.125, 1.3, 1.5, 1.75, 1.9)) {
                upstream.process(1.0 + time * 20.0)
                val scale = SkeletalAnimationEvaluator.evaluate(clip, time).bones.getValue("arm").scale
                for ((axis, pair) in listOf("x" to (upstream.boneValue("arm", "getScaleX") to scale.x),
                    "y" to (upstream.boneValue("arm", "getScaleY") to scale.y), "z" to (upstream.boneValue("arm", "getScaleZ") to scale.z))) {
                    if (pair.first != pair.second) differences += "$axis at $time: reference=${pair.first} native=${pair.second}"
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    }

    @TestFactory
    fun `processor expression keyframes preserve sampled float precision`() = listOf("numeric strings", "mixed expressions").map { mode -> dynamicTest(mode) {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val keys = root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["scale"] as ObjectNode
            keys.removeAll()
            keys.putArray("0.0").add(1.0).add(1.0).add(1.0)
            val middle = keys.putArray("1.0")
            if (mode == "numeric strings") middle.add("-1.0").add("-1.2").add("-0.8")
            else middle.add(-1.0).add("0 - 1.2").add("0 - 0.8")
            keys.putArray("2.0").add(1.0).add(1.0).add(1.0)
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            upstream.process(0.0); upstream.process(1.0)
            val differences = mutableListOf<String>()
            for (time in listOf(0.0, 0.125, 0.25, 0.3, 0.5, 0.75, 0.9, 1.0, 1.125, 1.3, 1.5, 1.75, 1.9)) {
                upstream.process(1.0 + time * 20.0)
                val scale = SkeletalAnimationEvaluator.evaluate(clip, time).bones.getValue("arm").scale
                for ((axis, pair) in listOf("x" to (upstream.boneValue("arm", "getScaleX") to scale.x),
                    "y" to (upstream.boneValue("arm", "getScaleY") to scale.y), "z" to (upstream.boneValue("arm", "getScaleZ") to scale.z))) {
                    if (pair.first != pair.second) differences += "$axis at $time: reference=${pair.first} native=${pair.second}"
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `processor eased numeric keyframes preserve sampled float precision`() = (
        listOf("Sine", "Quad", "Cubic", "Quart", "Quint", "Expo", "Circ", "Back", "Elastic", "Bounce")
            .flatMap { family -> listOf("In", "Out", "InOut").map { direction -> "ease$direction$family" to null } } +
            listOf("step" to null, "catmullrom" to null, "easeOutBack" to 1.2, "easeInElastic" to 0.3,
                "easeOutBounce" to 0.3, "step" to 3.0)
    ).flatMap { spec -> listOf("scale", "position").map { channel -> channel to spec } }.map { (channel, spec) ->
        val (easing, argument) = spec
        dynamicTest("$channel $easing argument $argument") {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val keys = root["animations"][UPSTREAM_WAVE]["bones"]["arm"][channel] as ObjectNode
            keys.removeAll()
            keys.putArray("0.0").add(1.0).add(1.0).add(1.0)
            val middle = keys.putObject("1.0"); middle.putArray("vector").add(-1.0).add(-1.2).add(-0.8); middle.put("easing", easing)
            val end = keys.putObject("2.0"); end.putArray("vector").add(1.0).add(1.0).add(1.0); end.put("easing", easing)
            if (argument != null) { middle.putArray("easingArgs").add(argument); end.putArray("easingArgs").add(argument) }
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            upstream.process(0.0); upstream.process(1.0)
            val differences = mutableListOf<String>()
            for (time in listOf(0.0, 0.125, 0.25, 0.3, 0.5, 0.75, 0.9, 1.0, 1.125, 1.3, 1.5, 1.75, 1.9)) {
                upstream.process(1.0 + time * 20.0)
                val pose = SkeletalAnimationEvaluator.evaluate(clip, time).bones.getValue("arm")
                val vector = if (channel == "scale") pose.scale else pose.translation
                val getter = if (channel == "scale") "getScale" else "getPos"
                for ((axis, pair) in listOf("x" to (upstream.boneValue("arm", "${getter}X") to vector.x),
                    "y" to (upstream.boneValue("arm", "${getter}Y") to vector.y), "z" to (upstream.boneValue("arm", "${getter}Z") to vector.z))) {
                    if (pair.first != pair.second) differences += "$axis at $time: reference=${pair.first} native=${pair.second}"
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `processor eased rotation keyframes follow reference within float conversion tolerance`() = listOf("linear", "easeInQuad", "easeInOutSine", "easeOutBack", "easeInExpo").map { easing -> dynamicTest(easing) {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val keys = root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["rotation"] as ObjectNode
            keys.removeAll()
            keys.putArray("0.0").add(0.0).add(0.0).add(0.0)
            val middle = keys.putObject("1.0"); middle.putArray("vector").add(67.8).add(-23.4).add(11.2); middle.put("easing", easing)
            val end = keys.putObject("2.0"); end.putArray("vector").add(0.0).add(0.0).add(0.0); end.put("easing", easing)
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            upstream.process(0.0); upstream.process(1.0)
            var exact = 0; var worst = 0f; var preciseDegreesExact = 0; var preciseRadiansExact = 0
            for (time in listOf(0.0, 0.125, 0.25, 0.3, 0.5, 0.75, 0.9, 1.0, 1.125, 1.3, 1.5, 1.75, 1.9)) {
                upstream.process(1.0 + time * 20.0)
                val pose = SkeletalAnimationEvaluator.evaluate(clip, time)
                val rotation = pose.bones.getValue("arm").rotation
                val transform = TransformInstance(1, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
                transform.reset(); pose.apply(mapOf("arm" to transform), SkeletalContentFormat.GECKOLIB)
                val applied = transform.partProperties()
                assertTrue(-upstream.boneValue("arm", "getRotX") == applied.getValue(CemTransformProperty.ROTATE_X), "$easing production X at $time")
                assertTrue(upstream.boneValue("arm", "getRotY") == applied.getValue(CemTransformProperty.ROTATE_Y), "$easing production Y at $time")
                assertTrue(-upstream.boneValue("arm", "getRotZ") == applied.getValue(CemTransformProperty.ROTATE_Z), "$easing production Z at $time")
                val radians = Vec3f(-rotation.x, -rotation.y, rotation.z).rad
                val position = if (time < 1.0) time else time - 1.0
                val weight = SkeletalAnimationEvaluator.easeDouble(easing, position, emptyList(), null)
                val signs = listOf(-1.0, -1.0, 1.0); val endpoints = listOf(67.8, -23.4, 11.2)
                for ((index, entry) in listOf("x" to (upstream.boneValue("arm", "getRotX") to radians.x),
                    "y" to (upstream.boneValue("arm", "getRotY") to radians.y), "z" to (upstream.boneValue("arm", "getRotZ") to radians.z)).withIndex()) {
                    val (axis, pair) = entry
                    val difference = kotlin.math.abs(pair.first - pair.second)
                    if (difference == 0f) exact++
                    val start = if (time < 1.0) 0.0 else endpoints[index]; val end = if (time < 1.0) endpoints[index] else 0.0
                    val preciseDegrees = (signs[index] * (start + (end - start) * weight) * Math.PI / 180.0).toFloat()
                    val startRadians = signs[index] * start * Math.PI / 180.0; val endRadians = signs[index] * end * Math.PI / 180.0
                    val preciseRadians = (startRadians + (endRadians - startRadians) * weight).toFloat()
                    if (pair.first == preciseDegrees) preciseDegreesExact++
                    if (pair.first == preciseRadians) preciseRadiansExact++
                    worst = maxOf(worst, difference)
                    assertTrue(difference <= 0.000001f, "$easing $axis at $time: reference=${pair.first} native=${pair.second}")
                }
            }
            assertEquals(39, preciseDegreesExact, "$easing double-degree control")
            assertEquals(39, preciseRadiansExact, "$easing double-radian control")
            println("Rotation precision $easing: exact=$exact/39 maxDifference=$worst radians; preciseDegrees=$preciseDegreesExact/39 preciseRadians=$preciseRadiansExact/39")
        }
    } }

    @TestFactory
    fun `processor easing boundary comparisons`() = listOf(
        "linear" to null, "step" to null, "step" to 3, "step" to 4,
        "easeInQuad" to null, "easeOutBack" to null, "easeOutBack" to 3,
    ).map { (easing, argument) -> dynamicTest("$easing argument $argument") {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val bones = root["animations"][UPSTREAM_WAVE]["bones"]
            for ((bone, channel) in listOf("root" to "rotation", "arm" to "rotation", "arm" to "position", "arm" to "scale")) {
                val keys = bones[bone][channel] as ObjectNode
                val vector = keys["1.0"]
                val key = Jackson.MAPPER.createObjectNode()
                key.set<com.fasterxml.jackson.databind.JsonNode>("vector", vector)
                key.put("easing", easing)
                if (argument != null) key.putArray("easingArgs").add(argument)
                keys.set<ObjectNode>("1.0", key)
            }
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            val differences = mutableListOf<String>()
            for (tick in listOf(0.0, 1.0, 20.998, 21.0, 21.002, 30.0)) {
                upstream.process(tick)
                val time = ((tick - 1.0) / 20.0).coerceAtLeast(0.0).toFloat()
                val pose = SkeletalAnimationEvaluator.evaluate(clip, time)
                val root = pose.bones.getValue("root")
                val arm = pose.bones.getValue("arm")
                val values = listOf(
                    "root.rotation.y" to (upstream.boneValue("root", "getRotY") to (-root.rotation.y * Math.PI / 180.0).toFloat()),
                    "arm.rotation.x" to (upstream.boneValue("arm", "getRotX") to (-arm.rotation.x * Math.PI / 180.0).toFloat()),
                    "arm.position.y" to (upstream.boneValue("arm", "getPosY") to arm.translation.y),
                    "arm.scale.x" to (upstream.boneValue("arm", "getScaleX") to arm.scale.x),
                )
                for ((channel, pair) in values) {
                    if (kotlin.math.abs(pair.first - pair.second) > 0.0001f) differences += "$channel at tick $tick: upstream=${pair.first} local=${pair.second}"
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    /** Feed marked keyframes through GeckoLib's actual processor, with startup epoch aligned. */
    @TestFactory
    fun `processor lerp mode comparisons`() = listOf(
        "linear first" to ("linear" to "0.0"), "catmull first" to ("catmullrom" to "0.0"),
        "catmull middle" to ("catmullrom" to "1.0"), "catmull last" to ("catmullrom" to "2.0"),
        "step first" to ("step" to "0.0"),
    ).map { (label, spec) -> dynamicTest(label) {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val bones = root["animations"][UPSTREAM_WAVE]["bones"]
            for ((bone, channel) in listOf("root" to "rotation", "arm" to "rotation", "arm" to "position", "arm" to "scale")) {
                val keys = bones[bone][channel] as ObjectNode
                val vector = keys[spec.second]
                val key = Jackson.MAPPER.createObjectNode().put("lerp_mode", spec.first)
                key.set<com.fasterxml.jackson.databind.JsonNode>("vector", vector)
                keys.set<ObjectNode>(spec.second, key)
            }
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            val differences = mutableListOf<String>()
            for (tick in listOf(0.0, 1.0, 6.0, 11.0, 16.0, 21.0, 26.0, 31.0, 36.0, 40.0)) {
                upstream.process(tick)
                val time = ((tick - 1.0) / 20.0).coerceAtLeast(0.0).toFloat()
                val pose = SkeletalAnimationEvaluator.evaluate(clip, time)
                val root = pose.bones.getValue("root"); val arm = pose.bones.getValue("arm")
                val values = listOf(
                    "root.rotation.y" to (upstream.boneValue("root", "getRotY") to (-root.rotation.y * Math.PI / 180.0).toFloat()),
                    "arm.rotation.x" to (upstream.boneValue("arm", "getRotX") to (-arm.rotation.x * Math.PI / 180.0).toFloat()),
                    "arm.position.y" to (upstream.boneValue("arm", "getPosY") to arm.translation.y),
                    "arm.scale.x" to (upstream.boneValue("arm", "getScaleX") to arm.scale.x),
                )
                for ((channel, pair) in values) if (kotlin.math.abs(pair.first - pair.second) > 0.0001f)
                    differences += "$channel at tick $tick: upstream=${pair.first} local=${pair.second}"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `processor pre post boundary comparisons`() = listOf(
        "pre only" to "1.0", "post only" to "1.0", "pre and post" to "1.0",
        "nested pre and post" to "1.0", "vector with pre and post" to "1.0",
        "pre and post" to "0.5", "pre and post" to "0.0",
    ).map { (mode, timestamp) -> dynamicTest("$mode at $timestamp") {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val keys = root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["position"] as ObjectNode
            val marker = Jackson.MAPPER.createObjectNode()
            fun vector(key: String, y: Int, nested: Boolean = false) {
                val parent = if (nested) marker.putObject(key) else marker
                parent.putArray(if (nested) "vector" else key).add(0).add(y).add(0)
            }
            when (mode) {
                "pre only" -> vector("pre", 2)
                "post only" -> vector("post", 6)
                "pre and post" -> { vector("pre", 2); vector("post", 6) }
                "nested pre and post" -> { vector("pre", 2, true); vector("post", 6, true) }
                "vector with pre and post" -> { vector("vector", 2); vector("pre", 4); vector("post", 6) }
            }
            keys.set<ObjectNode>(timestamp, marker)
            val ordered = keys.properties().map { it.key to it.value }.sortedBy { it.first.toDouble() }
            keys.removeAll()
            ordered.forEach { (time, value) -> keys.set<com.fasterxml.jackson.databind.JsonNode>(time, value) }
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            val differences = mutableListOf<String>()
            var playback = SkeletalAnimationController(mapOf(UPSTREAM_WAVE to clip), UPSTREAM_WAVE)
            var lastTime = 0.0
            for (tick in listOf(0.0, 1.0, 1.000001, 1.000002, 10.999998, 11.0, 11.000001, 11.000002, 20.998, 21.0, 21.000001, 21.000002, 21.002, 26.0, 31.0, 40.0)) {
                upstream.process(tick)
                val time = ((tick - 1.0) / 20.0).coerceAtLeast(0.0)
                val actual = playback.update(time - lastTime).bones.getValue("arm").translation.y
                lastTime = time
                val reference = upstream.boneValue("arm", "getPosY")
                if (kotlin.math.abs(reference - actual) > 0.0001f) differences += "tick $tick: upstream=$reference local=$actual"
                if (tick == 11.0 || tick == 21.0) {
                    val replacement = SkeletalAnimationController(mapOf(UPSTREAM_WAVE to clip))
                    assertTrue(replacement.restore(playback.snapshot()))
                    playback = replacement
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `processor expression keyframe comparisons`() = listOf(
        "numeric string" to "45", "constant arithmetic" to "20 + 25", "query value" to "query.test_value",
        "query arithmetic" to "query.test_value * 2 + 5", "query sine" to "math.sin(query.test_value) * 10",
        "explicit q variable" to "q.test_value", "query clamp" to "math.clamp(query.test_value, 0, 30)",
        "anim time query" to "query.anim_time * 10", "anim time q" to "q.anim_time * 10",
    ).map { (label, expression) -> dynamicTest(label) {
        lateinit var clip: SkeletalAnimationClip
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val bones = root["animations"][UPSTREAM_WAVE]["bones"]
            for ((bone, channel) in listOf("root" to "rotation", "arm" to "position", "arm" to "scale")) {
                val keys = bones[bone][channel] as ObjectNode
                keys.putArray("1.0").add(expression).add(expression).add(expression)
            }
            Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
            }
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            val differences = mutableListOf<String>()
            for (tick in listOf(0.0, 1.0, 6.0, 11.0, 16.0, 21.0, 26.0, 31.0, 40.0)) {
                val query = if (tick < 16.0) 45.0 else 20.0
                val time = ((tick - 1.0) / 20.0).coerceAtLeast(0.0)
                upstream.setMolang("query.test_value", query)
                upstream.setMolang("q.test_value", query)
                upstream.setMolang("query.anim_time", time)
                upstream.setMolang("q.anim_time", time)
                upstream.process(tick)
                val context = GeckoLibAnimationState(time.toFloat(), data = mapOf("query.test_value" to query, "q.test_value" to query, "q.anim_time" to time)).expressionContext()
                val pose = SkeletalAnimationEvaluator.evaluate(clip, time, context)
                val rotation = pose.bones.getValue("root").rotation
                val position = pose.bones.getValue("arm").translation
                val scale = pose.bones.getValue("arm").scale
                val values = listOf(
                    "rotation.x" to (upstream.boneValue("root", "getRotX") to (-rotation.x * Math.PI / 180.0).toFloat()),
                    "rotation.y" to (upstream.boneValue("root", "getRotY") to (-rotation.y * Math.PI / 180.0).toFloat()),
                    "rotation.z" to (upstream.boneValue("root", "getRotZ") to (rotation.z * Math.PI / 180.0).toFloat()),
                    "position.x" to (upstream.boneValue("arm", "getPosX") to position.x),
                    "position.y" to (upstream.boneValue("arm", "getPosY") to position.y),
                    "position.z" to (upstream.boneValue("arm", "getPosZ") to position.z),
                    "scale.x" to (upstream.boneValue("arm", "getScaleX") to scale.x),
                    "scale.y" to (upstream.boneValue("arm", "getScaleY") to scale.y),
                    "scale.z" to (upstream.boneValue("arm", "getScaleZ") to scale.z),
                )
                for ((channel, pair) in values) if (kotlin.math.abs(pair.first - pair.second) > 0.0001f)
                    differences += "$channel tick $tick: upstream=${pair.first} local=${pair.second}"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `reference leading decimal expression controls`() = listOf(
        "leading decimal" to ("Math.cos((query.anim_time - 1) * 1440) * -.3" to 0.0f),
        "explicit zero" to ("Math.cos((query.anim_time - 1) * 1440) * -0.3" to -0.3f),
    ).map { (name, input) -> dynamicTest(name) {
        val (expression, expected) = input
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            (root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["position"] as ObjectNode)
                .putArray("1.0").add(expression).add(0).add(0)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            for (tick in listOf(0.0, 1.0, 21.0)) {
                upstream.setMolang("query.anim_time", ((tick - 1.0) / 20.0).coerceAtLeast(0.0))
                upstream.process(tick)
            }
            assertEquals(expected, upstream.boneValue("arm", "getPosX"), 0.0001f)
        }
    } }

    @Test
    fun `reference leading decimal diagnostic`() {
        val expressions = listOf(".3", "-.3", ".3 + 1", "1 + .3", "0.3", "-0.3", "Math.cos(0) * .3", "Math.cos(0) * -.3", ".4 + .25", "2 * .5 + 4", "Math.sin(.5)", "0.3 + .3", ".3 * 2")
        val observed = linkedMapOf<String, Float>()
        val native = linkedMapOf<String, Float>()
        for (expression in expressions) {
            lateinit var clip: SkeletalAnimationClip
            val edit: (ByteArray) -> ByteArray = { bytes ->
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                (root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["position"] as ObjectNode).putArray("1.0").add(expression).add(0).add(0)
                Jackson.MAPPER.writeValueAsBytes(root).also { encoded ->
                    clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), encoded.inputStream()).getValue(UPSTREAM_WAVE)
                }
            }
            withControllers(editFixture = edit) { upstream, _, _ ->
                for (tick in listOf(0.0, 1.0, 21.0)) upstream.process(tick)
                observed[expression] = upstream.boneValue("arm", "getPosX")
                native[expression] = SkeletalAnimationEvaluator.evaluate(clip, 1.0).bones.getValue("arm").translation.x
            }
        }
        assertEquals(linkedMapOf(".3" to 0.3f, "-.3" to -0.3f, ".3 + 1" to 1f, "1 + .3" to 1f,
            "0.3" to 0.3f, "-0.3" to -0.3f, "Math.cos(0) * .3" to 0f, "Math.cos(0) * -.3" to 0f,
            ".4 + .25" to 0f, "2 * .5 + 4" to 4f, "Math.sin(.5)" to 0f, "0.3 + .3" to 0.3f, ".3 * 2" to 0f), observed)
        assertEquals(observed, native, "Minosoft Gecko expression evaluation")
    }

    @TestFactory
    fun `reference unset Naturalist query values`() = listOf("this", "query.vertical_speed", "q.target_y_rotation", "query.unknown_acceptance_value", "q.unknown_acceptance_value", "query.some_other_missing_value + 2", "q.some_other_missing_value * 7").map { expression -> dynamicTest(expression) {
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            (root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["position"] as ObjectNode).putArray("1.0").add(expression).add(0).add(0)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(editFixture = edit) { upstream, local, _ ->
            var previous = 0.0
            var actual = 0f
            for (tick in listOf(0.0, 1.0, 21.0)) {
                upstream.process(tick)
                actual = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat())).bones.getValue("arm").translation.x
                previous = tick
            }
            assertEquals(if (expression.endsWith(" + 2")) 2f else 0f, upstream.boneValue("arm", "getPosX"), 0.0001f)
            assertEquals(upstream.boneValue("arm", "getPosX"), actual, 0.0001f)
        }
    } }

    @Test
    fun `unset this does not inherit the preceding bone position in the reference processor`() {
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            (root["animations"][UPSTREAM_WAVE]["bones"]["arm"]["position"] as ObjectNode).putArray("1.0").add("this").add(0).add(0)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(editFixture = edit) { upstream, _, _ ->
            upstream.process(0.0); upstream.process(1.0)
            val bone = upstream.bone("arm")
            bone.javaClass.getMethod("setPosX", Float::class.javaPrimitiveType).invoke(bone, 7f)
            assertEquals(7f, upstream.boneValue("arm", "getPosX"))
            upstream.process(21.0)
            assertEquals(0f, upstream.boneValue("arm", "getPosX"), 0.0001f)
        }
    }

    @TestFactory
    fun `live animation time query comparisons`() = listOf("query.anim_time", "q.anim_time").flatMap { queryName -> listOf(1.0, 2.0).map { speed -> dynamicTest("$queryName at speed $speed") {
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val bones = root["animations"][UPSTREAM_WAVE]["bones"]
            for ((bone, channel) in listOf("root" to "rotation", "arm" to "position")) {
                val keys = bones[bone][channel] as ObjectNode
                for (time in listOf("0.0", "1.0", "2.0")) keys.putArray(time).add(0).add(queryName).add(0)
            }
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(speed = speed, editFixture = edit) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            var previous = 1000.0
            for (tick in listOf(1000.0, 1000.0, 1001.0, 1005.0, 1010.0, 1020.0, 1030.0, 1039.0)) {
                upstream.process(tick)
                val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat()))
                previous = tick
                val rotation = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
                val position = pose.bones.getValue("arm").translation.y
                for ((name, pair) in listOf("rotation" to (upstream.boneValue("root", "getRotY") to rotation), "position" to (upstream.boneValue("arm", "getPosY") to position))) {
                    if (kotlin.math.abs(pair.first - pair.second) > 0.0001f) differences += "$name tick $tick: upstream=${pair.first} local=${pair.second}"
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } } }

    @TestFactory
    fun `live lifetime query comparisons`() = listOf("query.life_time", "q.life_time").flatMap { queryName -> listOf(1.0, 2.0).map { speed -> dynamicTest("$queryName lifetime at speed $speed") {
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val bones = root["animations"][UPSTREAM_WAVE]["bones"]
            for ((bone, channel) in listOf("root" to "rotation", "arm" to "position")) {
                val keys = bones[bone][channel] as ObjectNode
                for (time in listOf("0.0", "1.0", "2.0")) keys.putArray(time).add(0).add(queryName).add(0)
            }
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(speed = speed, editFixture = edit) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            var previous = 1000.0
            for (tick in listOf(1000.0, 1000.0, 1000.5, 1001.0, 1005.25, 1010.0, 1020.0, 1030.0, 1040.0, 1041.0)) {
                upstream.setReferenceLifetime(tick)
                upstream.process(tick)
                val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState(GeckoLibAnimationState.entityLifetimeSeconds(tick.toInt(), (tick % 1.0).toFloat())))
                previous = tick
                val rotation = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
                val position = pose.bones.getValue("arm").translation.y
                for ((name, pair) in listOf("rotation" to (upstream.boneValue("root", "getRotY") to rotation), "position" to (upstream.boneValue("arm", "getPosY") to position))) {
                    if (kotlin.math.abs(pair.first - pair.second) > 0.0001f) differences += "$name tick $tick: upstream=${pair.first} local=${pair.second}"
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } } }

    /** Direct upstream processor samples on the exact candidate, with its startup epoch aligned. */

}
