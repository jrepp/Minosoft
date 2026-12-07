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

package de.bixilon.minosoft.assets.model.skeletal.runtime

import it.unimi.dsi.fastutil.doubles.Double2DoubleFunction
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawLoopType
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Differential checks execute the pinned upstream library, not a copied oracle. */
class GeckoUpstreamEasingTest {
    @Test
    fun `built in easing matches exact upstream 4_4_4 transformers`() {
        val reference = System.getProperty("gecko.referenceJar")
        assumeTrue(reference != null, "No GeckoLib reference artifact configured")
        val jar = Path.of(requireNotNull(reference)).toAbsolutePath().normalize()
        require(Files.isRegularFile(jar) && Files.size(jar) in 1..MAX_JAR_BYTES) { "Invalid reference jar" }
        val bytes = Files.readAllBytes(jar)
        val digest = MessageDigest.getInstance("SHA-512").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(EXPECTED_SHA512, digest, "Reference jar differs from the pinned fabric-stack artifact")
        URLClassLoader(arrayOf(jar.toUri().toURL()), javaClass.classLoader).use { loader ->
            val type = loader.loadClass("software.bernie.geckolib.core.animation.EasingType")
            val registered = type.getField("EASING_TYPES").get(null) as Map<*, *>
            assertTrue(registered.isNotEmpty())
            val build = type.getMethod("buildTransformer", Double::class.javaObjectType)
            for ((rawName, easing) in registered) {
                val name = rawName as String
                assertTrue(SkeletalAnimationEvaluator.isBuiltInEasing(name), "Missing upstream easing $name")
                for (argument in listOf(null, 2.0, 2.5, 3.0, 4.0, 7.0)) {
                    val transform = build.invoke(easing, argument) as Double2DoubleFunction
                    for (time in (0..256).map { it / 256.0f } + listOf(1.0f / 3.0f, 2.0f / 3.0f)) {
                        val expected = transform.applyAsDouble(time.toDouble()).toFloat()
                        val actual = SkeletalAnimationEvaluator.ease(name, time, argument?.let { listOf(it.toFloat()) } ?: emptyList())
                        assertEquals(expected, actual, 0.00001f, "$name argument=$argument time=$time")
                    }
                }
            }
        }
    }

    @Test
    fun `raw animation stages match exact upstream 4_4_4 builder`() {
        val reference = System.getProperty("gecko.referenceJar")
        assumeTrue(reference != null, "No GeckoLib reference artifact configured")
        val jar = Path.of(requireNotNull(reference)).toAbsolutePath().normalize()
        require(Files.isRegularFile(jar) && Files.size(jar) in 1..MAX_JAR_BYTES) { "Invalid reference jar" }
        val digest = MessageDigest.getInstance("SHA-512").digest(Files.readAllBytes(jar)).joinToString("") { "%02x".format(it) }
        assertEquals(EXPECTED_SHA512, digest)
        URLClassLoader(arrayOf(jar.toUri().toURL()), javaClass.classLoader).use { loader ->
            val rawType = loader.loadClass("software.bernie.geckolib.core.animation.RawAnimation")
            val loopType = loader.loadClass("software.bernie.geckolib.core.animation.Animation\$LoopType")
            val referenceRaw = rawType.getMethod("begin").invoke(null)
            fun append(name: String, vararg args: Any) {
                val types = args.map { if (it is Int) Int::class.javaPrimitiveType else String::class.java }.toTypedArray()
                assertTrue(rawType.getMethod(name, *types).invoke(referenceRaw, *args) === referenceRaw)
            }
            append("thenPlay", "idle")
            append("thenWait", 7)
            append("thenPlayXTimes", "walk", 3)
            append("thenLoop", "run")
            append("thenPlayAndHold", "stop")
            val actual = GeckoLibRawAnimation.begin().thenPlay("idle").thenWait(7).thenPlayXTimes("walk", 3).thenLoop("run").thenPlayAndHold("stop")
            val referenceStages = rawType.getMethod("getAnimationStages").invoke(referenceRaw) as List<*>
            assertEquals(referenceStages.size, actual.stages.size)
            val loops = GeckoLibRawLoopType.entries.associateWith { loopType.getField(it.name).get(null) }
            for ((index, referenceStage) in referenceStages.withIndex()) {
                val stage = requireNotNull(referenceStage)
                val type = stage.javaClass
                val candidate = actual.stages[index]
                assertEquals(type.getMethod("animationName").invoke(stage), candidate.animation)
                assertEquals(type.getMethod("additionalTicks").invoke(stage), candidate.additionalTicks)
                assertTrue(type.getMethod("loopType").invoke(stage) === loops.getValue(candidate.loopType))
            }
        }
    }

    private companion object {
        const val MAX_JAR_BYTES = 64L * 1024 * 1024
        const val EXPECTED_SHA512 = "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568"
    }
}
