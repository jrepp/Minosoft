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
class GeckoUpstreamControllerQueueTest : GeckoUpstreamControllerTestBase() {
    @TestFactory
    fun `queue transitions with waits and changing speed match upstream`() = listOf(
        Triple("short wait", 2, 5),
        Triple("long wait", 8, 5),
        Triple("short wait without transition", 2, 0),
    ).flatMap { (label, wait, transition) -> listOf(false, true).map { absolute -> dynamicTest("$label ${if (absolute) "absolute" else "delta"}") {
        var speed = 1.0
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                .putObject("0.1").put("effect", "test:queue-final")
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(events = true, twoStage = true, waitTicks = wait, transitionTicks = transition, speedHandler = { speed }, editFixture = edit) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            val observed = mutableSetOf<String?>()
            val localEvents = mutableListOf<String>()
            val observedEvents = mutableSetOf<String>()
            var comparedPoses = 0
            val comparedStages = mutableSetOf<String?>()
            local.eventConsumer = { _, event -> localEvents += describe(event) }
            for (tick in (0..140).map(Int::toDouble)) {
                speed = when (tick.toInt()) {
                    in 15..18, in 55..58 -> 0.0
                    in 25..28, in 70..73 -> 2.0
                    in 35..38, in 85..88 -> 0.5
                    else -> 1.0
                }
                upstream.setSpeed(speed)
                upstream.events.clear(); localEvents.clear()
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = if (absolute) tick else null))
                val reference = State(upstream.triggered(), upstream.current())
                val actual = State(local.isPlayingTriggeredAnimation("main"), local.current("main"))
                observed += reference.clip
                observedEvents += upstream.events
                if (reference != actual) differences += "tick $tick speed $speed: upstream=$reference local=$actual"
                if (upstream.events != localEvents) differences += "tick $tick events: upstream=${upstream.events} local=$localEvents"
                if ((reference.clip == UPSTREAM_WAVE || reference.clip == UPSTREAM_TRIGGER || reference.clip == "internal.wait") && "root" in pose.bones && "arm" in pose.bones) {
                    comparedPoses++
                    comparedStages += reference.clip
                    val root = pose.bones.getValue("root")
                    val arm = pose.bones.getValue("arm")
                    val channels = listOf(
                        "root.rotation.y" to (upstream.boneValue("root", "getRotY") to (-root.rotation.y * Math.PI / 180.0).toFloat()),
                        "arm.rotation.x" to (upstream.boneValue("arm", "getRotX") to (-arm.rotation.x * Math.PI / 180.0).toFloat()),
                        "arm.rotation.z" to (upstream.boneValue("arm", "getRotZ") to (arm.rotation.z * Math.PI / 180.0).toFloat()),
                        "arm.position.y" to (upstream.boneValue("arm", "getPosY") to arm.translation.y),
                        "arm.scale.x" to (upstream.boneValue("arm", "getScaleX") to arm.scale.x),
                    )
                    for ((channel, values) in channels) if (kotlin.math.abs(values.first - values.second) > 0.0001f)
                        differences += "tick $tick $channel: upstream=${values.first} local=${values.second}"
                }
                if (tick == 17.0 || tick == 57.0 || tick == 86.0)
                    assertEquals(1, local.restore(local.snapshot()), "restore at tick $tick")
            }
            assertTrue("internal.wait" in observed && UPSTREAM_TRIGGER in observed && null in observed, "reference must exercise wait, final stage and completion: $observed")
            assertTrue(comparedPoses >= 20, "reference must compare sustained animation poses: $comparedPoses")
            assertTrue(comparedStages.containsAll(listOf(UPSTREAM_WAVE, "internal.wait", UPSTREAM_TRIGGER)), "missing stage pose comparisons: $comparedStages")
            assertTrue("SOUND:test:queue-final" in observedEvents && "SOUND:test:step" in observedEvents, "reference must deliver both stage events: $observedEvents")
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } } }

    @TestFactory
    fun `reference final stage event after a wait and speed changes`() = listOf(2 to 30, 8 to 39).map { (wait, expectedTick) ->
        dynamicTest("wait $wait ticks") {
            var speed = 1.0
            val edit: (ByteArray) -> ByteArray = { bytes ->
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                    .putObject("0.1").put("effect", "test:queue-final")
                Jackson.MAPPER.writeValueAsBytes(root)
            }
            withControllers(events = true, twoStage = true, waitTicks = wait, transitionTicks = 5,
                speedHandler = { speed }, editFixture = edit) { upstream, _, _ ->
                val hits = mutableListOf<Int>()
                for (tick in 0..100) {
                    speed = when (tick) {
                        in 15..18, in 55..58 -> 0.0
                        in 25..28, in 70..73 -> 2.0
                        in 35..38, in 85..88 -> 0.5
                        else -> 1.0
                    }
                    upstream.setSpeed(speed); upstream.events.clear(); upstream.process(tick.toDouble())
                    if ("SOUND:test:queue-final" in upstream.events) {
                        assertEquals(UPSTREAM_TRIGGER, upstream.current())
                        hits += tick
                    }
                }
                assertEquals(listOf(expectedTick), hits)
            }
        }
    }

    @TestFactory
    fun `queued wait dispatches final stage event boundaries`() = listOf(1, 2, 8).flatMap { wait -> listOf(0, 2, 5).map { transition ->
        dynamicTest("wait $wait transition $transition ticks") {
            val edit: (ByteArray) -> ByteArray = { bytes ->
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                val sounds = (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                for (time in listOf("0.0", "0.05", "0.1", "0.15", "0.25"))
                    sounds.putObject(time).put("effect", "test:final-$time")
                Jackson.MAPPER.writeValueAsBytes(root)
            }
            withControllers(twoStage = true, waitTicks = wait, transitionTicks = transition, editFixture = edit) { upstream, local, _ ->
                val actual = mutableListOf<String>()
                val seen = mutableSetOf<String>()
                val differences = mutableListOf<String>()
                local.eventConsumer = { _, event -> actual += describe(event) }
                for (tick in 0..100) {
                    upstream.events.clear(); actual.clear()
                    observe(upstream, local, tick.toDouble())
                    seen += upstream.events
                    if (upstream.events != actual) differences += "$tick: ${upstream.events}/$actual"
                    if (tick == 46 || tick == 52) assertEquals(1, local.restore(local.snapshot()))
                }
                assertEquals(5, seen.size, "reference should dispatch all final-stage events")
                assertTrue(differences.isEmpty(), differences.joinToString("; "))
            }
        }
    } }

    @TestFactory
    fun `consecutive waits preserve queue state and event delivery`() = listOf(0, 5).map { transition ->
        dynamicTest("transition $transition ticks") {
            val edit: (ByteArray) -> ByteArray = { bytes ->
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                val sounds = (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                sounds.putObject("0.0").put("effect", "test:final-start")
                sounds.putObject("0.1").put("effect", "test:final-later")
                Jackson.MAPPER.writeValueAsBytes(root)
            }
            withControllers(events = true, twoStage = true, waitTicks = 2, secondWaitTicks = 3,
                transitionTicks = transition, editFixture = edit) { upstream, local, _ ->
                val localEvents = mutableListOf<String>()
                val differences = mutableListOf<String>()
                val seen = mutableSetOf<String>()
                var waitUpdates = 0
                local.eventConsumer = { _, event -> localEvents += describe(event) }
                for (tick in 0..120) {
                    upstream.events.clear(); localEvents.clear()
                    val (reference, actual) = observe(upstream, local, tick.toDouble())
                    if (tick == 0) assertEquals(4, requireNotNull(local.snapshot().layers.getValue("main").queue).stages.size, "two distinct wait stages")
                    if (reference.clip == "internal.wait") waitUpdates++
                    seen += upstream.events
                    if (reference != actual || upstream.events != localEvents)
                        differences += "$tick: state $reference/$actual events ${upstream.events}/$localEvents"
                    if (tick == 45 || tick == 51) assertEquals(1, local.restore(local.snapshot()))
                }
                assertTrue(waitUpdates >= 5, "reference must exercise both waits: $waitUpdates")
                assertTrue("SOUND:test:final-start" in seen && "SOUND:test:final-later" in seen, "reference must dispatch both final events: $seen")
                assertTrue(differences.isEmpty(), differences.joinToString("; "))
            }
        }
    }

    @TestFactory
    fun `sparse wait transitions preserve final stage events`() = listOf(2, 8).flatMap { wait -> listOf(0, 5).flatMap { transition -> listOf(0.5, 1.0, 2.0).map { speed ->
        dynamicTest("wait $wait transition $transition speed $speed") {
            val edit: (ByteArray) -> ByteArray = { bytes ->
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                val sounds = (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                for (time in listOf("0.0", "0.05", "0.1", "0.15", "0.25", "0.5"))
                    sounds.putObject(time).put("effect", "test:sparse-$time")
                Jackson.MAPPER.writeValueAsBytes(root)
            }
            withControllers(twoStage = true, waitTicks = wait, transitionTicks = transition, speed = speed, editFixture = edit) { upstream, local, _ ->
                val localEvents = mutableListOf<String>()
                val differences = mutableListOf<String>()
                val seen = mutableSetOf<String>()
                var sawWait = false
                local.eventConsumer = { _, event -> localEvents += describe(event) }
                for (tick in (0..240 step 3)) {
                    upstream.events.clear(); localEvents.clear()
                    val (reference, actual) = observe(upstream, local, tick.toDouble())
                    sawWait = sawWait || reference.clip == "internal.wait"
                    seen += upstream.events
                    if (reference != actual || upstream.events != localEvents)
                        differences += "$tick: state $reference/$actual events ${upstream.events}/$localEvents"
                    if (tick == 45 || tick == 54) assertEquals(1, local.restore(local.snapshot()))
                }
                assertTrue(sawWait && seen.isNotEmpty(), "reference must visit the wait and dispatch events: $seen")
                assertTrue(differences.isEmpty(), differences.joinToString("; "))
            }
        }
    } } }

    @TestFactory
    fun `sparse queued events follow changing speed`() = listOf(0, 5).map { transition ->
        dynamicTest("transition $transition ticks") {
            var speed = 1.0
            val edit: (ByteArray) -> ByteArray = { bytes ->
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                val sounds = (root["animations"][UPSTREAM_TRIGGER] as ObjectNode).putObject("sound_effects")
                for (time in listOf("0.0", "0.1", "0.25", "0.5"))
                    sounds.putObject(time).put("effect", "test:varying-$time")
                Jackson.MAPPER.writeValueAsBytes(root)
            }
            withControllers(twoStage = true, waitTicks = 8, transitionTicks = transition,
                speedHandler = { speed }, editFixture = edit) { upstream, local, _ ->
                val actualEvents = mutableListOf<String>()
                val differences = mutableListOf<String>()
                val seen = mutableSetOf<String>()
                var sawWait = false
                val stageSpeeds = mutableMapOf<String, MutableSet<Double>>()
                local.eventConsumer = { _, event -> actualEvents += describe(event) }
                for (tick in 0..240 step 3) {
                    speed = when ((tick / 3) % 20) {
                        in 4..5 -> 0.0
                        in 8..10 -> 2.0
                        in 14..16 -> 0.5
                        else -> 1.0
                    }
                    upstream.setSpeed(speed); upstream.events.clear(); actualEvents.clear()
                    val (reference, actual) = observe(upstream, local, tick.toDouble())
                    sawWait = sawWait || reference.clip == "internal.wait"
                    reference.clip?.let { stageSpeeds.getOrPut(it) { mutableSetOf() }.add(speed) }
                    seen += upstream.events
                    if (reference != actual || upstream.events != actualEvents)
                        differences += "$tick speed $speed: state $reference/$actual events ${upstream.events}/$actualEvents"
                    if (tick == 45 || tick == 54) assertEquals(1, local.restore(local.snapshot()))
                }
                assertTrue(sawWait && seen.isNotEmpty(), "reference must reach wait and deliver final-stage events: $seen")
                assertTrue(stageSpeeds["internal.wait"].orEmpty().size >= 2 && stageSpeeds[UPSTREAM_TRIGGER].orEmpty().size >= 2,
                    "reference must change speed in wait and final stage: $stageSpeeds")
                assertTrue(differences.isEmpty(), differences.joinToString("; "))
            }
        }
    }

    @TestFactory
    fun `completion cadence comparisons`() = linkedMapOf(
        "regular updates" to Cadence(listOf(40.0, 41.0, 59.0, 60.0, 61.0, 62.0, 63.0)),
        "sparse updates" to Cadence(listOf(41.0, 60.0, 61.0, 80.0, 81.0)),
        "repeated timestamps" to Cadence(listOf(40.0, 40.0, 41.0, 41.0, 60.0, 61.0, 62.0, 63.0)),
        "five tick transition" to Cadence(listOf(40.0, 41.0, 44.0, 45.0, 46.0, 60.0, 65.0, 66.0, 70.0, 71.0, 72.0), transitionTicks = 5),
        "double speed completion" to Cadence(listOf(40.0, 41.0, 45.0, 50.0, 51.0, 52.0, 53.0), speed = 2.0),
    ).map { (name, cadence) -> dynamicTest(name) {
        withControllers(speed = cadence.speed, transitionTicks = cadence.transitionTicks) { upstream, local, _ ->
            for (tick in listOf(0.0, 0.001, 10.0, 40.0)) observe(upstream, local, tick)
            assertEquals(upstream.trigger("trigger"), local.trigger("main", "trigger"))
            val differences = mutableListOf<String>()
            for (tick in cadence.ticks) {
                val (reference, actual) = observe(upstream, local, tick)
                if (reference != actual) differences += "tick $tick: upstream=$reference local=$actual"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }


}
