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
class GeckoUpstreamControllerAnimationTest : GeckoUpstreamControllerTestBase() {
    @TestFactory
    fun `changing speed follows the current playback epoch`() = listOf(
        "faster then slower" to listOf(5.0 to 1.0, 6.0 to 2.0, 7.0 to 0.5, 8.0 to 1.0),
        "pause then resume" to listOf(5.0 to 1.0, 6.0 to 0.0, 7.0 to 0.0, 8.0 to 1.0),
    ).map { (name, ticks) -> dynamicTest(name) {
        var speed = 1.0
        withControllers(speedHandler = { speed }) { upstream, local, _ ->
            upstream.process(0.0); local.update(0f, GeckoLibAnimationState(0f))
            upstream.process(1.0); local.update(0f, GeckoLibAnimationState(0.05f))
            var previous = 1.0
            val differences = mutableListOf<String>()
            for ((tick, nextSpeed) in ticks) {
                speed = nextSpeed
                upstream.setSpeed(speed)
                upstream.process(tick)
                val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat()))
                previous = tick
                val reference = upstream.boneValue("root", "getRotY")
                val expected = (((tick - 1.0) * speed) * Math.PI / 40.0).toFloat()
                assertTrue(kotlin.math.abs(reference - expected) < 0.0001f, "Unexpected reference speed epoch at $tick: $reference versus $expected")
                val actual = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
                if (kotlin.math.abs(reference - actual) > 0.0001f) differences += "tick $tick at speed $speed: upstream=$reference local=$actual"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `changing speed across loop and queue boundaries matches upstream`() = listOf(
        "loop with fast forward and pause" to false,
        "two stage queue with fast forward and pause" to true,
    ).map { (label, queue) -> dynamicTest(label) {
        var speed = 1.0
        val addFinalStageEvent: (ByteArray) -> ByteArray = { bytes ->
            if (!queue) bytes else {
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                    .putObject("0.1").put("effect", "test:final-stage")
                Jackson.MAPPER.writeValueAsBytes(root)
            }
        }
        withControllers(events = true, twoStage = queue, speedHandler = { speed }, editFixture = addFinalStageEvent) { upstream, local, _ ->
            val localEvents = mutableListOf<String>()
            local.eventConsumer = { _, event -> localEvents += describe(event) }
            upstream.process(0.0); local.update(0f, GeckoLibAnimationState(0f))
            upstream.process(1.0); local.update(0f, GeckoLibAnimationState(0.05f))
            var previous = 1.0
            val differences = mutableListOf<String>()
            for ((tick, nextSpeed) in listOf(10.0 to 1.0, 19.0 to 2.0, 20.0 to 2.0,
                21.0 to 0.5, 39.0 to 1.0, 40.0 to 1.0, 41.0 to 1.0,
                42.0 to 0.0, 43.0 to 0.0, 44.0 to 1.0, 55.0 to 2.0,
                56.0 to 0.5, 57.0 to 0.5, 58.0 to 1.0, 80.0 to 1.0, 81.0 to 1.0)) {
                speed = nextSpeed
                upstream.setSpeed(speed)
                upstream.events.clear(); localEvents.clear()
                upstream.process(tick)
                val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat()))
                previous = tick
                val reference = upstream.boneValue("root", "getRotY")
                val actual = pose.bones["root"]?.let { (-it.rotation.y * Math.PI / 180.0).toFloat() }
                val referenceState = State(upstream.triggered(), upstream.current())
                val localState = State(local.isPlayingTriggeredAnimation("main"), local.current("main"))
                if (queue && tick == 56.0) {
                    assertEquals(listOf("SOUND:test:final-stage"), upstream.events, "reference must exercise a rearmed final-stage event")
                    val referenceArm = upstream.boneValue("arm", "getRotZ")
                    val localArm = ((pose.bones.getValue("arm").rotation.z) * Math.PI / 180.0).toFloat()
                    assertTrue(kotlin.math.abs(referenceArm - localArm) < 0.0001f, "resumed final-stage pose: $referenceArm / $localArm")
                }
                if (referenceState != localState || upstream.events != localEvents || (actual != null && kotlin.math.abs(reference - actual) > 0.0001f))
                    differences += "tick $tick speed $speed: state $referenceState/$localState, events ${upstream.events}/$localEvents, rotation $reference/$actual"
                if (tick == 43.0 || tick == 55.0) assertEquals(1, local.restore(local.snapshot()), "restore during pause or after completion")
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `completed queue reentry follows repeated speed changes`() = listOf(
        "repeated stop and rewind" to listOf(64.0 to 1.0, 65.0 to 0.25, 66.0 to 2.0, 67.0 to 0.25, 68.0 to 2.0, 69.0 to 0.25),
        "pause and resume after completion" to listOf(64.0 to 1.0, 65.0 to 0.0, 66.0 to 0.25, 67.0 to 2.0, 68.0 to 0.0, 69.0 to 0.25),
    ).map { (label, changes) -> dynamicTest(label) {
        var speed = 1.0
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                .putObject("0.1").put("effect", "test:reentry")
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(twoStage = true, speedHandler = { speed }, editFixture = edit) { upstream, local, _ ->
            val localEvents = mutableListOf<String>()
            local.eventConsumer = { _, event -> localEvents += describe(event) }
            val differences = mutableListOf<String>()
            var previous = 0.0
            var stopped = 0
            var resumed = 0
            var referenceEvents = 0
            var wasStopped = false
            for ((tick, nextSpeed) in listOf(0.0 to 1.0, 1.0 to 1.0, 41.0 to 1.0, 42.0 to 1.0, 43.0 to 1.0) + changes) {
                speed = nextSpeed
                upstream.setSpeed(speed)
                upstream.events.clear(); localEvents.clear()
                upstream.process(tick)
                val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat()))
                previous = tick
                val reference = upstream.current()
                val actual = local.current("main")
                referenceEvents += upstream.events.count { it == "SOUND:test:reentry" }
                if (reference != actual || upstream.events != localEvents)
                    differences += "tick $tick speed $speed: clip $reference/$actual, events ${upstream.events}/$localEvents"
                if (tick > 43.0) {
                    assertEquals(reference == null, local.hasAnimationFinished("main"), "finished state at $tick")
                    assertEquals(reference != null, local.isPlayingQueuedAnimation("main"), "queue state at $tick")
                    assertEquals(reference == UPSTREAM_TRIGGER, local.isCurrentAnimationStage("main", UPSTREAM_TRIGGER), "stage state at $tick")
                }
                if (reference == UPSTREAM_TRIGGER && tick > 43.0) {
                    if (wasStopped) resumed++
                    wasStopped = false
                    val expected = upstream.boneValue("arm", "getRotZ")
                    val observed = ((pose.bones["arm"]?.rotation?.z ?: 0f) * Math.PI / 180.0).toFloat()
                    if (kotlin.math.abs(expected - observed) > 0.0001f)
                        differences += "tick $tick: arm $expected/$observed"
                } else if (reference == null && tick > 43.0) {
                    if (!wasStopped) stopped++
                    wasStopped = true
                    assertEquals(1, local.restore(local.snapshot()), "restore stopped controller")
                }
            }
            assertTrue(stopped >= 2 && resumed >= 2, "reference must repeatedly stop and resume: $stopped/$resumed")
            assertTrue(referenceEvents >= 2, "reference must replay the final-stage event: $referenceEvents")
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }


}
