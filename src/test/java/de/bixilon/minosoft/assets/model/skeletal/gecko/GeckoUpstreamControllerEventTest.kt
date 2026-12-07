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
class GeckoUpstreamControllerEventTest : GeckoUpstreamControllerTestBase() {
    @Test
    fun `speed rewind and restored snapshot do not replay fired events`() {
        var speed = 1.0
        withControllers(events = true, speedHandler = { speed }) { upstream, local, _ ->
            val localEvents = mutableListOf<String>()
            local.eventConsumer = { _, event -> localEvents += describe(event) }
            upstream.process(0.0); local.update(0f, GeckoLibAnimationState(0f))
            upstream.process(1.0); local.update(0f, GeckoLibAnimationState(0.05f))
            var previous = 1.0
            val differences = mutableListOf<String>()
            for ((tick, nextSpeed) in listOf(6.0 to 1.0, 7.0 to 2.0, 8.0 to 0.0, 9.0 to 1.0, 12.0 to 1.0, 17.0 to 1.0)) {
                speed = nextSpeed
                upstream.setSpeed(speed)
                upstream.events.clear(); localEvents.clear()
                upstream.process(tick)
                val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat()))
                previous = tick
                val reference = upstream.boneValue("root", "getRotY")
                val actual = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
                if (upstream.events != localEvents || kotlin.math.abs(reference - actual) > 0.0001f)
                    differences += "tick $tick: events ${upstream.events}/$localEvents, rotation $reference/$actual"
                if (tick == 8.0) assertEquals(1, local.restore(local.snapshot()), "restore paused clock")
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    }

    /** GeckoLib resets its playback epoch when the initial transition ends, even when it is zero length. */
    @TestFactory
    fun `startup cadence playback epoch comparisons`() = listOf(0.25, 1.0, 5.0, 10.0).map { firstTick ->
        dynamicTest("first update at tick $firstTick") {
            withControllers { upstream, local, _ ->
                val differences = mutableListOf<String>()
                for (tick in listOf(0.0, firstTick, firstTick + 1.0, firstTick + 2.0)) {
                    val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                    upstream.process(tick)
                    val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat()))
                    val reference = upstream.boneValue("root", "getRotY")
                    val actual = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
                    val expected = ((tick - firstTick).coerceAtLeast(0.0) * Math.PI / 40.0).toFloat()
                    assertTrue(kotlin.math.abs(reference - expected) < 0.0001f,
                        "Reference startup epoch changed at tick $tick: expected $expected, got $reference")
                    if (kotlin.math.abs(reference - actual) > 0.0001f) differences += "tick $tick: upstream=$reference local=$actual"
                }
                assertTrue(differences.isEmpty(), differences.joinToString("; "))
            }
        }
    }

    @TestFactory
    fun `startup timestamp and transition comparisons`() = listOf(
        Triple("first process after zero", listOf(5.0, 6.0, 7.0, 8.0), 0),
        Triple("same timestamp twice", listOf(0.0, 0.0, 1.0, 2.0), 0),
        Triple("same timestamp three times", listOf(0.0, 0.0, 0.0, 1.0, 2.0), 0),
        Triple("nonzero transition", listOf(0.0, 1.0, 5.0, 6.0, 7.0), 5),
    ).map { (label, ticks, transitionTicks) -> dynamicTest(label) {
        withControllers(transitionTicks = transitionTicks) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            for (tick in ticks) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat()))
                val reference = upstream.boneValue("root", "getRotY")
                val actual = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
                if (kotlin.math.abs(reference - actual) > 0.0001f) differences += "tick $tick: upstream=$reference local=$actual"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `transition rotation precision follows pinned processor within tolerance`() = listOf("delta", "absolute").map { mode -> dynamicTest(mode) {
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val keys = root["animations"][UPSTREAM_WAVE]["bones"]["root"]["rotation"] as ObjectNode
            keys.removeAll()
            for (time in listOf("0.0", "1.0", "2.0")) keys.putArray(time).add(67.8).add(-23.4).add(11.2)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(transitionTicks = 5, editFixture = edit) { upstream, local, _ ->
            var exact = 0; var worst = 0f; var retained = 0; var preciseControlExact = 0
            for (tick in listOf(0.0, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0, 4.5, 5.0, 5.5, 6.0, 7.0)) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = if (mode == "absolute") tick else null))
                val bone = pose.bones.getValue("root")
                if (bone.preciseRotationDegrees != null) retained++
                val transform = TransformInstance(1, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
                transform.reset(); pose.apply(mapOf("root" to transform), SkeletalContentFormat.GECKOLIB)
                val applied = transform.partProperties()
                val pairs = listOf(-upstream.boneValue("root", "getRotX") to applied.getValue(CemTransformProperty.ROTATE_X),
                    upstream.boneValue("root", "getRotY") to applied.getValue(CemTransformProperty.ROTATE_Y),
                    -upstream.boneValue("root", "getRotZ") to applied.getValue(CemTransformProperty.ROTATE_Z))
                val weight = (tick / 5.0).coerceIn(0.0, 1.0)
                val preciseControl = listOf(67.8, 23.4, -11.2).map { (it * weight * Math.PI / 180.0).toFloat() }
                println("Transition rotation sample: tick=$tick weight=$weight reference=${pairs.map { it.first }} native=${pairs.map { it.second }} doubleControl=$preciseControl")
                for ((index, pair) in pairs.withIndex()) {
                    val (reference, actual) = pair
                    val difference = kotlin.math.abs(reference - actual)
                    if (difference == 0f) exact++
                    if (reference == preciseControl[index]) preciseControlExact++
                    worst = maxOf(worst, difference)
                    assertTrue(difference <= 0.000001f, "tick $tick: reference=$reference native=$actual")
                }
            }
            assertEquals(39, preciseControlExact, "Double-precision transition control")
            if (mode == "absolute") assertEquals(39, exact, "Absolute-clock production transition")
            println("Transition rotation precision $mode: exact=$exact/39 maxDifference=$worst radians; precisePoses=$retained/13; directDoubleControl=$preciseControlExact/39")
        }
    } }

    @TestFactory
    fun `triggered rotation transitions follow nonzero and interrupted source poses`() =
        listOf("settled" to 10.0, "interrupted" to 2.0).flatMap { source -> listOf(false, true).flatMap { animated -> listOf(0.5, 1.0, 2.0).map { speed -> Triple(source, animated, speed) } } }.map { (sourceSpec, animated, speed) ->
        val (label, triggerTick) = sourceSpec
        dynamicTest("$label target ${if (animated) "animated" else "constant"} speed $speed") {
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val source = root["animations"][UPSTREAM_WAVE]["bones"]["root"]["rotation"] as ObjectNode
            source.removeAll()
            for (time in listOf("0.0", "1.0", "2.0")) source.putArray(time).add(67.8).add(-23.4).add(11.2)
            val targetBones = root["animations"][UPSTREAM_TRIGGER]["bones"] as ObjectNode
            val target = targetBones.putObject("root").putObject("rotation")
            target.putArray("0.0").add(-13.7).add(38.9).add(20.2)
            if (animated) target.putArray("1.0").add(29.3).add(-41.7).add(7.1)
            else target.putArray("1.0").add(-13.7).add(38.9).add(20.2)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(speed = speed, transitionTicks = 5, editFixture = edit) { upstream, local, _ ->
            var exact = 0; var total = 0; var worst = 0f; var retained = 0
            val sourceTicks = if (label == "settled") listOf(0.0, 1.0, 2.0, 5.0, 6.0, triggerTick) else listOf(0.0, 1.0, triggerTick)
            fun sample(tick: Double) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = tick))
                val bone = pose.bones.getValue("root")
                if (bone.preciseRotationDegrees != null) retained++
                val transform = TransformInstance(1, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
                transform.reset(); pose.apply(mapOf("root" to transform), SkeletalContentFormat.GECKOLIB)
                val applied = transform.partProperties()
                val pairs = listOf(-upstream.boneValue("root", "getRotX") to applied.getValue(CemTransformProperty.ROTATE_X),
                    upstream.boneValue("root", "getRotY") to applied.getValue(CemTransformProperty.ROTATE_Y),
                    -upstream.boneValue("root", "getRotZ") to applied.getValue(CemTransformProperty.ROTATE_Z))
                println("Triggered rotation sample $label: tick=$tick reference=${pairs.map { it.first }} native=${pairs.map { it.second }} preciseDegrees=${bone.preciseRotationDegrees}")
                for ((reference, actual) in pairs) {
                    val difference = kotlin.math.abs(reference - actual); total++
                    if (difference == 0f) exact++
                    worst = maxOf(worst, difference)
                    assertTrue(difference <= 0.000001f, "$label tick $tick: reference=$reference native=$actual")
                }
            }
            sourceTicks.forEach(::sample)
            assertTrue(kotlin.math.abs(upstream.boneValue("root", "getRotX")) > 0.01f, "Transition source must be nonzero")
            assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger"))
            val offsets = listOf(0.0, .5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0, 4.5, 5.0, 5.5, 6.0, 8.0) + if (speed <= 1.0) listOf(10.0, 15.0) else emptyList()
            for (offset in offsets) {
                sample(triggerTick + offset)
                if (offset == 2.0) assertEquals(1, local.restore(local.snapshot()), "Restore during trigger transition")
            }
            assertEquals(total, exact, "$label animated=$animated speed=$speed transform-applied transition angles")
            println("Triggered rotation precision $label animated=$animated speed=$speed: exact=$exact/$total maxDifference=$worst radians; precisePoses=$retained")
        }
    } }

    @TestFactory
    fun `changing speed during triggered rotation transition follows pinned processor`() = listOf("delta", "absolute").map { mode -> dynamicTest(mode) {
        var speed = 1.0
        val edit: (ByteArray) -> ByteArray = { input ->
            val root = Jackson.MAPPER.readTree(input) as ObjectNode
            val source = root["animations"][UPSTREAM_WAVE]["bones"]["root"]["rotation"] as ObjectNode
            source.removeAll()
            for (time in listOf("0.0", "1.0", "2.0")) source.putArray(time).add(67.8).add(-23.4).add(11.2)
            val target = (root["animations"][UPSTREAM_TRIGGER]["bones"] as ObjectNode).putObject("root").putObject("rotation")
            target.putArray("0.0").add(-13.7).add(38.9).add(20.2)
            target.putArray("1.0").add(29.3).add(-41.7).add(7.1)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(speedHandler = { speed }, transitionTicks = 5, editFixture = edit) { upstream, local, _ ->
            var exact = 0; var total = 0; var worst = 0f
            fun sample(tick: Double, nextSpeed: Double) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                speed = nextSpeed; upstream.setSpeed(speed); upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = if (mode == "absolute") tick else null))
                val transform = TransformInstance(1, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
                transform.reset(); pose.apply(mapOf("root" to transform), SkeletalContentFormat.GECKOLIB)
                val applied = transform.partProperties()
                val pairs = listOf(-upstream.boneValue("root", "getRotX") to applied.getValue(CemTransformProperty.ROTATE_X),
                    upstream.boneValue("root", "getRotY") to applied.getValue(CemTransformProperty.ROTATE_Y),
                    -upstream.boneValue("root", "getRotZ") to applied.getValue(CemTransformProperty.ROTATE_Z))
                println("Changing-speed rotation sample $mode tick=$tick speed=$speed reference=${pairs.map { it.first }} native=${pairs.map { it.second }} referenceState=${upstream.current()}/${upstream.triggered()} nativeState=${local.current("main")}/${local.isPlayingTriggeredAnimation("main")} referenceDetails=${upstream.diagnostics()}")
                for ((reference, actual) in pairs) {
                    val difference = kotlin.math.abs(reference - actual); total++
                    if (difference == 0f) exact++
                    worst = maxOf(worst, difference)
                }
            }
            listOf(0.0, 1.0, 2.0).forEach { sample(it, 1.0) }
            assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger"))
            val schedule = listOf(2.0 to 1.0, 2.5 to 1.0, 3.0 to 0.0, 3.5 to 0.0,
                4.0 to .5, 4.5 to .5, 5.0 to 2.0, 5.5 to 1.0, 6.0 to 1.0, 7.0 to .5, 8.0 to 1.0, 9.0 to 1.0)
            for ((tick, nextSpeed) in schedule) {
                sample(tick, nextSpeed)
                if (tick == 4.0) assertEquals(1, local.restore(local.snapshot()))
            }
            println("Changing-speed rotation $mode: exact=$exact/$total maxDifference=$worst radians")
            assertTrue(worst <= 0.000001f, "$mode maximum rotation difference $worst radians")
        }
    } }

    @TestFactory
    fun `reference trigger pause lifecycle trace`() = listOf("settled" to 10.0, "interrupted" to 2.0).flatMap { source -> listOf(false, true).map { immediate -> source to immediate } }.map { (source, immediate) ->
        val (label, triggerTick) = source
        dynamicTest("$label immediate=$immediate") {
        var speed = 1.0
        withControllers(speedHandler = { speed }, transitionTicks = 5) { upstream, local, _ ->
            fun sample(tick: Double, nextSpeed: Double) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                speed = nextSpeed; upstream.setSpeed(speed); upstream.process(tick)
                local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = tick))
                val snapshot = local.snapshot().layers.getValue("main")
                println("Trigger pause lifecycle $label immediate=$immediate tick=$tick speed=$speed reference=${upstream.current()}/${upstream.triggered()} native=${local.current("main")}/${local.isPlayingTriggeredAnimation("main")} referenceDetails=${upstream.diagnostics()} nativePhase=${snapshot.startupPhase} nativeQueue=${snapshot.queue?.stageIndex}/${snapshot.queue?.stages?.size} nativeElapsed=${snapshot.controller.preciseElapsedSeconds} nativeTransition=${snapshot.controller.preciseTransitionElapsedSeconds} nativeEpoch=${snapshot.animationClockEpochTicks}")
            }
            val initial = if (label == "settled") listOf(0.0, 1.0, 2.0, 5.0, 6.0, triggerTick) else listOf(0.0, 1.0, triggerTick)
            initial.forEach { sample(it, 1.0) }
            assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger"))
            for ((offset, nextSpeed) in listOf(0.0 to 1.0, .5 to (if (immediate) 0.0 else 1.0), 1.0 to 0.0, 1.5 to 0.0, 2.0 to 0.0, 2.5 to 1.0, 3.0 to 1.0)) {
                sample(triggerTick + offset, nextSpeed)
            }
        }
    } }

    @TestFactory
    fun `reference transition stage clears at zero speed`() = listOf(false, true).flatMap { triggered ->
        listOf(0.0, 0.000001, 0.1, 0.49, 0.5, 0.51, 1.0).map { triggered to it }
    }.map { (triggered, reduced) -> dynamicTest("triggered=$triggered speed=$reduced") {
        var speed = 1.0
        withControllers(speedHandler = { speed }, transitionTicks = 5) { upstream, local, _ ->
            fun sample(tick: Double, nextSpeed: Double) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                speed = nextSpeed; upstream.setSpeed(speed); upstream.process(tick)
                local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = tick))
                println("Transition regression triggered=$triggered reduced=$reduced tick=$tick speed=$speed reference=${upstream.current()}/${upstream.triggered()} details=${upstream.diagnostics()} native=${local.current("main")}/${local.isPlayingTriggeredAnimation("main")}")
                if (tick == 4.0 || tick == 4.5) {
                    assertEquals(if (reduced == 0.0) null else if (triggered) UPSTREAM_TRIGGER else UPSTREAM_WAVE, upstream.current())
                    assertEquals(triggered && (reduced != 0.0 || tick == 4.0), upstream.triggered())
                    assertEquals(upstream.current(), local.current("main"), "native stage at $tick")
                    assertEquals(upstream.triggered(), local.isPlayingTriggeredAnimation("main"), "native trigger at $tick")
                }
            }
            listOf(0.0, 1.0, 2.0).forEach { sample(it, 1.0) }
            if (triggered) { assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger")) }
            sample(2.0, 1.0); sample(3.0, 1.0); sample(4.0, reduced); sample(4.5, reduced); sample(5.0, reduced)
        }
    } }

    @TestFactory
    fun `retrigger while zero speed stop is pending matches pinned processor`() = listOf(false, true).flatMap { initialTrigger ->
        listOf(0.0, 1.0).flatMap { resumedSpeed -> listOf("original", "constant", "keyframed", "disjoint").flatMap { fixtureMode ->
            (listOf("single", "overlay-after", "overlay-before") + if (fixtureMode == "disjoint") listOf("remove-overlay", "remove-overlay-before", "remove-overlay-missing") else emptyList()).flatMap { layering ->
                (if (fixtureMode == "disjoint") listOf(1.0, 4.0) else listOf(1.0)).map { Triple(initialTrigger, resumedSpeed, fixtureMode) to (layering to it) }
            }
        } }
    }.map { (case, layerCase) ->
        val (initialTrigger, resumedSpeed, fixtureMode) = case
        val (layering, resetTicks) = layerCase
        dynamicTest("initialTrigger=$initialTrigger resumedSpeed=$resumedSpeed fixture=$fixtureMode layering=$layering resetTicks=$resetTicks") {
        var speed = 1.0
        lateinit var replacement: (Boolean) -> GeckoLibControllerSet
        val missingClip = layering == "remove-overlay-missing"
        val overlayClip = if (missingClip) "animation.fixture.overlay" else UPSTREAM_TRIGGER
        withControllers(speedHandler = { speed }, transitionTicks = 5, boneResetTicks = resetTicks, secondController = layering != "single", reverseControllers = layering == "overlay-before" || layering == "remove-overlay-before", overlayClip = overlayClip, removeOverlayClipOnReplacement = missingClip, localFactorySink = { replacement = it }, editFixture = { bytes ->
            if (fixtureMode == "original") bytes else {
                val fixture = Jackson.MAPPER.readTree(bytes) as ObjectNode
                for (name in listOf(UPSTREAM_WAVE, UPSTREAM_TRIGGER)) for (boneName in listOf("root", "arm")) {
                    val bones = fixture["animations"][name]["bones"] as ObjectNode
                    val bone = bones[boneName] as? ObjectNode ?: bones.putObject(boneName)
                    val sign = if (name == UPSTREAM_WAVE) 1.0 else -1.0
                    val multiplier = if (boneName == "root") 1.0 else 0.5
                    for ((channel, values) in mapOf("position" to listOf(3.0, -2.0, 5.0), "rotation" to listOf(25.0, -35.0, 45.0), "scale" to listOf(1.4, 0.7, 1.8))) {
                        fun adjusted(v: Double) = if (channel == "scale") 1.0 + (v - 1.0) * sign * multiplier else v * sign * multiplier
                        val first = values.map(::adjusted)
                        bone.remove(channel)
                        if (fixtureMode == "disjoint" && ((name == UPSTREAM_WAVE && channel == "scale") || (name == UPSTREAM_TRIGGER && channel != "scale"))) continue
                        if (fixtureMode == "constant" || fixtureMode == "disjoint") first.forEach { bone.withArray(channel).add(it) }
                        else {
                            val keyframes = bone.putObject(channel)
                            first.forEach { keyframes.withArray("0.0").add(it) }
                            values.map { if (channel == "scale") 1.0 + (adjusted(it) - 1.0) * 1.4 else adjusted(it) * 1.4 }.forEach { keyframes.withArray("0.25").add(it) }
                        }
                    }
                }
                if (missingClip) (fixture["animations"] as ObjectNode).set<ObjectNode>(overlayClip, (fixture["animations"][UPSTREAM_TRIGGER] as ObjectNode).deepCopy())
                Jackson.MAPPER.writeValueAsBytes(fixture)
            }
        }) { upstream, local, _ ->
            assertEquals(upstream.controllerOrder(), local.controllerNames, "Reference controller iteration order")
            var active = local
            val differences = mutableListOf<String>()
            fun sample(tick: Double, nextSpeed: Double) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                speed = nextSpeed; upstream.setSpeed(speed); upstream.process(tick)
                val pose = active.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = tick))
                val referenceState = upstream.current() to upstream.triggered()
                val nativeState = active.current("main") to active.isPlayingTriggeredAnimation("main")
                if (referenceState != nativeState) differences += "tick=$tick reference=$referenceState native=$nativeState"
                for (boneName in listOf("root", "arm")) {
                    val bone = pose.bones[boneName] ?: SkeletalBonePose()
                    val expected = listOf("getPosX", "getPosY", "getPosZ", "getRotX", "getRotY", "getRotZ", "getScaleX", "getScaleY", "getScaleZ").map { upstream.boneValue(boneName, it) }
                    val actual = listOf(bone.translation.x, bone.translation.y, bone.translation.z,
                        (-bone.rotation.x * Math.PI / 180.0).toFloat(), (-bone.rotation.y * Math.PI / 180.0).toFloat(), (bone.rotation.z * Math.PI / 180.0).toFloat(),
                        bone.scale.x, bone.scale.y, bone.scale.z)
                    expected.indices.forEach { index -> if (kotlin.math.abs(expected[index] - actual[index]) > 0.00001f)
                        differences += "tick=$tick bone=$boneName component=$index reference=${expected[index]} native=${actual[index]}" }
                }
            }
            listOf(0.0, 1.0, 2.0).forEach { sample(it, 1.0) }
            if (initialTrigger) { assertTrue(upstream.trigger("trigger")); assertTrue(active.trigger("main", "trigger")) }
            sample(2.0, 1.0); sample(2.5, 1.0); sample(3.0, 0.0)
            val referenceTriggered = upstream.trigger("trigger")
            val nativeTriggered = active.trigger("main", "trigger")
            assertEquals(referenceTriggered, nativeTriggered)
            listOf(3.25, 3.5, 4.0, 4.5, 5.0, 6.0).forEach {
                sample(it, resumedSpeed)
                if (it == 3.25 && fixtureMode == "disjoint") {
                    val snapshot = active.snapshot()
                    active.update(.01f, GeckoLibAnimationState(.1725f, animationClockTicks = 3.45))
                    if (layering.startsWith("remove-overlay")) upstream.removeController("overlay")
                    active = replacement(!layering.startsWith("remove-overlay"))
                    assertEquals(if (layering == "single" || layering.startsWith("remove-overlay")) 1 else 2, active.restore(snapshot))
                }
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `two controllers preserve active channels during zero speed reset`() = listOf("position", "rotation", "scale").flatMap { channel ->
        listOf(false, true).flatMap { shared -> listOf(false, true).flatMap { reversed -> listOf(false, true).map { keyframed -> Triple(channel, shared, reversed) to keyframed } } }
    }.map { (case, keyframed) ->
        val (mainChannel, shared, reversed) = case
        dynamicTest("channel=$mainChannel shared=$shared reversed=$reversed keyframed=$keyframed") {
        var speed = 1.0
        var selectBase = true
        withControllers(speedHandler = { speed }, predicateEnabled = { selectBase }, transitionTicks = 5, secondController = true, reverseControllers = reversed, editFixture = { bytes ->
            val fixture = Jackson.MAPPER.readTree(bytes) as ObjectNode
            for (name in listOf(UPSTREAM_WAVE, UPSTREAM_TRIGGER)) {
                val bones = fixture["animations"][name]["bones"] as ObjectNode
                bones.removeAll()
                val channel = if (name == UPSTREAM_WAVE || shared) mainChannel else when (mainChannel) {
                    "position" -> "rotation"; "rotation" -> "scale"; else -> "position"
                }
                val values = when (channel) {
                    "position" -> if (name == UPSTREAM_WAVE) listOf(4.0, 2.0, 3.0) else listOf(-6.0, 1.0, 2.0)
                    "rotation" -> if (name == UPSTREAM_WAVE) listOf(12.0, 28.0, -15.0) else listOf(-18.0, 35.0, 23.0)
                    else -> if (name == UPSTREAM_WAVE) listOf(1.4, 0.7, 1.8) else listOf(0.6, 1.3, 1.2)
                }
                for (boneName in listOf("root", "arm")) {
                    val bone = bones.putObject(boneName)
                    fun adjusted(value: Double, multiplier: Double) = if (channel == "scale") 1.0 + (value - 1.0) * multiplier else value * multiplier
                    val first = values.map { adjusted(it, if (boneName == "root") 1.0 else 0.5) }
                    if (keyframed) {
                        val keyframes = bone.putObject(channel)
                        first.forEach { keyframes.withArray("0.0").add(it) }
                        first.map { adjusted(it, 1.4) }.forEach { keyframes.withArray("0.25").add(it) }
                    } else first.forEach { bone.withArray(channel).add(it) }
                }
            }
            Jackson.MAPPER.writeValueAsBytes(fixture)
        }) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            for (tick in listOf(0.0, 1.0, 2.0, 3.0, 3.25, 3.5, 4.0, 5.0, 6.0)) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                if (tick >= 3.0) { speed = 0.0; selectBase = false }
                upstream.setSpeed(speed); upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = tick))
                for (boneName in listOf("root", "arm")) {
                    val bone = pose.bones.getValue(boneName)
                    val expected = listOf("getPosX", "getPosY", "getPosZ", "getRotX", "getRotY", "getRotZ", "getScaleX", "getScaleY", "getScaleZ").map { upstream.boneValue(boneName, it) }
                    val actual = listOf(bone.translation.x, bone.translation.y, bone.translation.z,
                        (-bone.rotation.x * Math.PI / 180.0).toFloat(), (-bone.rotation.y * Math.PI / 180.0).toFloat(), (bone.rotation.z * Math.PI / 180.0).toFloat(),
                        bone.scale.x, bone.scale.y, bone.scale.z)
                    println("Two controller reset channel=$mainChannel shared=$shared reversed=$reversed keyframed=$keyframed bone=$boneName tick=$tick reference=$expected native=$actual referenceMain=${upstream.current()} nativeMain=${local.current("main")}")
                    expected.indices.forEach { index -> if (kotlin.math.abs(expected[index] - actual[index]) > 0.00001f)
                        differences += "bone=$boneName tick=$tick component=$index reference=${expected[index]} native=${actual[index]}" }
                }
                if (tick == 3.25) assertEquals(2, local.restore(local.snapshot()))
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @TestFactory
    fun `reference stopped bone reset across channels`() = listOf(1.0, 4.0).map { resetTicks -> dynamicTest("reset=$resetTicks") {
        var speed = 1.0
        var selectBase = true
        withControllers(speedHandler = { speed }, predicateEnabled = { selectBase }, transitionTicks = 5, boneResetTicks = resetTicks, editFixture = { bytes ->
            val fixture = Jackson.MAPPER.readTree(bytes) as ObjectNode
            for (name in listOf(UPSTREAM_WAVE, UPSTREAM_TRIGGER)) {
                val bone = fixture["animations"][name]["bones"]["root"] as? ObjectNode
                    ?: (fixture["animations"][name]["bones"] as ObjectNode).putObject("root")
                for ((channel, values) in mapOf("rotation" to listOf(67.8, -23.4, 11.2), "position" to listOf(3.2, -5.4, 7.6), "scale" to listOf(1.4, 0.7, 1.8))) {
                    val array = bone.putArray(channel); values.forEach { array.add(it) }
                }
            }
            Jackson.MAPPER.writeValueAsBytes(fixture)
        }) { upstream, local, _ ->
            var resetStart: List<Float>? = null
            fun sample(tick: Double, nextSpeed: Double) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                speed = nextSpeed; upstream.setSpeed(speed); upstream.process(tick)
                local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = tick))
                val values = listOf("getRotX", "getRotY", "getRotZ", "getPosX", "getPosY", "getPosZ", "getScaleX", "getScaleY", "getScaleZ").map { upstream.boneValue("root", it) }
                println("Stopped bone reset duration=$resetTicks tick=$tick current=${upstream.current()} triggered=${upstream.triggered()} pose=$values details=${upstream.diagnostics()}")
                if (tick == 3.0) {
                    resetStart = values
                    assertTrue(values.take(6).all { kotlin.math.abs(it) > 0.001f })
                    assertTrue(values.drop(6).all { kotlin.math.abs(it - 1f) > 0.001f })
                    assertTrue(upstream.triggered())
                } else if (tick > 3.0) {
                    assertEquals(null, upstream.current())
                    assertTrue(!upstream.triggered())
                    val start = requireNotNull(resetStart)
                    val fraction = ((tick - 3.0) / resetTicks).coerceIn(0.0, 1.0).toFloat()
                    values.forEachIndexed { index, actual ->
                        val rest = if (index < 6) 0f else 1f
                        val expected = start[index] + (rest - start[index]) * fraction
                        assertTrue(kotlin.math.abs(expected - actual) < 0.00001f, "duration=$resetTicks tick=$tick component=$index expected=$expected actual=$actual")
                    }
                }
            }
            listOf(0.0, 1.0, 2.0).forEach { sample(it, 1.0) }
            assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger")); selectBase = false
            sample(2.0, 1.0); sample(2.5, 1.0)
            listOf(3.0, 3.25, 3.5, 3.75, 4.0, 4.5, 5.0, 6.0, 7.0, 8.0).forEach { sample(it, 0.0) }
            assertTrue(!upstream.triggered())
        }
    } }

    @TestFactory
    fun `stopped triggered pose resets all channels like pinned processor`() = listOf("delta", "absolute").flatMap { mode -> listOf(1.0, 4.0).map { mode to it } }.map { (mode, resetTicks) -> dynamicTest("$mode reset=$resetTicks") {
        var speed = 1.0
        var selectBase = true
        withControllers(speedHandler = { speed }, predicateEnabled = { selectBase }, transitionTicks = 5, boneResetTicks = resetTicks, editFixture = { bytes ->
            val fixture = Jackson.MAPPER.readTree(bytes) as ObjectNode
            for (name in listOf(UPSTREAM_WAVE, UPSTREAM_TRIGGER)) {
                val bones = fixture["animations"][name]["bones"] as ObjectNode
                val bone = bones["root"] as? ObjectNode ?: bones.putObject("root")
                for ((channel, values) in mapOf("rotation" to listOf(67.8, -23.4, 11.2), "position" to listOf(3.2, -5.4, 7.6), "scale" to listOf(1.4, 0.7, 1.8))) {
                    val array = bone.putArray(channel); values.forEach { array.add(it) }
                }
            }
            Jackson.MAPPER.writeValueAsBytes(fixture)
        }) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            fun sample(tick: Double, nextSpeed: Double) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                speed = nextSpeed; upstream.setSpeed(speed); upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = if (mode == "absolute") tick else null))
                val root = pose.bones.getValue("root")
                val transform = TransformInstance(1, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
                transform.reset(); pose.apply(mapOf("root" to transform), SkeletalContentFormat.GECKOLIB)
                val applied = transform.partProperties()
                val expected = listOf(-upstream.boneValue("root", "getRotX"), upstream.boneValue("root", "getRotY"), -upstream.boneValue("root", "getRotZ"),
                    upstream.boneValue("root", "getPosX"), upstream.boneValue("root", "getPosY"), upstream.boneValue("root", "getPosZ"),
                    upstream.boneValue("root", "getScaleX"), upstream.boneValue("root", "getScaleY"), upstream.boneValue("root", "getScaleZ"))
                val actual = listOf(applied.getValue(CemTransformProperty.ROTATE_X), applied.getValue(CemTransformProperty.ROTATE_Y), applied.getValue(CemTransformProperty.ROTATE_Z),
                    root.translation.x, root.translation.y, root.translation.z, root.scale.x, root.scale.y, root.scale.z)
                expected.indices.forEach { index -> if (kotlin.math.abs(expected[index] - actual[index]) > 0.00001f)
                    differences += "tick=$tick component=$index reference=${expected[index]} native=${actual[index]}" }
                if (upstream.current() != local.current("main") || upstream.triggered() != local.isPlayingTriggeredAnimation("main"))
                    differences += "tick=$tick referenceState=${upstream.current()}/${upstream.triggered()} nativeState=${local.current("main")}/${local.isPlayingTriggeredAnimation("main")}"
            }
            listOf(0.0, 1.0, 2.0).forEach { sample(it, 1.0) }
            assertTrue(upstream.trigger("trigger")); assertTrue(local.trigger("main", "trigger")); selectBase = false
            sample(2.0, 1.0); sample(2.5, 1.0)
            listOf(3.0, 3.25, 3.5, 3.75, 4.0, 4.5, 5.0, 6.0, 7.0, 8.0).forEach { tick ->
                sample(tick, 0.0)
                if (tick == 3.25) assertEquals(1, local.restore(local.snapshot()))
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @Test
    fun `transition snapshot preserves the upstream playback epoch`() = withControllers(transitionTicks = 5) { upstream, local, _ ->
        val differences = mutableListOf<String>()
        for (tick in listOf(0.0, 1.0, 2.0, 4.0, 5.0, 6.0, 7.0)) {
            val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
            upstream.process(tick)
            val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat()))
            val reference = upstream.boneValue("root", "getRotY")
            val actual = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
            if (kotlin.math.abs(reference - actual) > 0.0001f) differences += "tick $tick: upstream=$reference local=$actual"
            if (tick == 2.0) {
                val saved = local.snapshot()
                assertEquals(de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibStartupPhase.TRANSITIONING, saved.layers.getValue("main").startupPhase)
                assertEquals(1, local.restore(saved))
            }
        }
        assertTrue(differences.isEmpty(), differences.joinToString("; "))
    }

    @TestFactory
    fun `triggered clip pose cadence comparisons`() = listOf(
        Triple("zero transition regular", 1.0, 0),
        Triple("zero transition double speed", 2.0, 0),
        Triple("five tick transition", 1.0, 5),
        Triple("five tick transition double speed", 2.0, 5),
    ).map { (label, speed, transition) -> dynamicTest(label) {
        withControllers(speed = speed, transitionTicks = transition) { upstream, local, _ ->
            for (tick in listOf(0.0, 0.001, 10.0, 40.0)) observe(upstream, local, tick)
            assertTrue(upstream.trigger("trigger"))
            assertTrue(local.trigger("main", "trigger"))
            val differences = mutableListOf<String>()
            for (tick in listOf(40.0, 41.0, 42.0, 44.0, 45.0, 46.0, 50.0, 55.0, 59.0)) {
                val delta = ((tick - upstream.lastTick) / 20.0).toFloat()
                upstream.process(tick)
                val pose = local.update(delta, GeckoLibAnimationState((tick / 20.0).toFloat()))
                val reference = upstream.boneValue("arm", "getRotZ")
                val actual = ((pose.bones["arm"]?.rotation?.z ?: 0f) * Math.PI / 180.0).toFloat()
                if (kotlin.math.abs(reference - actual) > 0.0001f) differences += "tick $tick: upstream=$reference local=$actual"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    /** Align startup separately so this probes only Gecko's loop-reset cadence. */
    @Test
    fun `reference keeps its absolute epoch immediately below a loop boundary`() = withControllers { upstream, _, _ ->
        val epoch = 2.0000009536743164
        val before = 42.00000083446503
        val after = 42.340000838041306
        upstream.process(1.340000867843628)
        upstream.process(epoch)
        assertEquals(epoch, upstream.tickOffset(), "reference startup epoch")
        upstream.process(before)
        assertEquals(epoch, upstream.tickOffset(), "the sample is still below the two-second loop")
        upstream.process(after)
        assertEquals(after, upstream.tickOffset(), "the reference resets on the next sample")
    }

    @Test
    fun `reference resets its absolute epoch immediately above a loop boundary`() = withControllers { upstream, _, _ ->
        val epoch = 1.160003662109375
        val before = 40.98000431060791
        val after = 41.16000437736511
        upstream.process(0.8000036478042603)
        upstream.process(epoch)
        assertEquals(epoch, upstream.tickOffset(), "reference startup epoch")
        upstream.process(before)
        assertEquals(epoch, upstream.tickOffset(), "the preceding sample is below the loop boundary")
        upstream.process(after)
        assertEquals(after, upstream.tickOffset(), "the just-above-boundary sample resets the reference")
    }

    @Test
    fun `absolute clock follows upstream through speed changes and restore`() {
        var speed = 1.0
        withControllers(speedHandler = { speed }) { upstream, local, _ ->
            var previous: Double? = null
            val differences = mutableListOf<String>()
            for ((tick, nextSpeed) in listOf(0.0 to 1.0, 1.0 to 1.0, 5.0 to 1.0, 10.0 to 2.0, 12.0 to 0.5,
                15.0 to 0.0, 17.0 to 1.0, 25.0 to 2.0, 31.0 to 1.0, 41.0 to 1.0, 42.0 to 1.0, 45.0 to 0.5)) {
                speed = nextSpeed
                upstream.setSpeed(speed); upstream.process(tick)
                val delta = previous?.let { (tick - it) / 20.0 } ?: 0.0
                val pose = local.update(delta.toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = tick))
                val values = listOf(
                    upstream.boneValue("root", "getRotY") to (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat(),
                    upstream.boneValue("arm", "getPosY") to pose.bones.getValue("arm").translation.y,
                )
                if (values.any { kotlin.math.abs(it.first - it.second) > 0.0001f }) differences += "tick $tick speed $speed: $values"
                if (tick == 15.0) assertEquals(1, local.restore(local.snapshot()), "restore paused absolute clock")
                previous = tick
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    }

    @TestFactory
    fun `loop reset discards overshoot at the observed update`() = listOf(
        "exact" to listOf(41.0, 42.0, 46.0, 81.0, 82.0),
        "sparse" to listOf(50.0, 51.0, 55.0, 91.0, 92.0),
        "multiple cycles skipped" to listOf(125.0, 126.0, 130.0, 165.0, 166.0),
        "zero-time event" to listOf(41.0, 42.0, 81.0, 82.0),
    ).map { (label, ticks) -> dynamicTest(label) {
        withControllers(events = true, editFixture = { bytes ->
            if (label != "zero-time event") bytes else {
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                val sounds = root["animations"][UPSTREAM_WAVE]["sound_effects"] as ObjectNode
                val event = sounds.remove("0.25")
                sounds.set<com.fasterxml.jackson.databind.JsonNode>("0.0", event)
                Jackson.MAPPER.writeValueAsBytes(root)
            }
        }) { upstream, local, _ ->
            val localEvents = mutableListOf<String>()
            local.eventConsumer = { _, event -> localEvents += describe(event) }
            upstream.process(0.0); local.update(0f, GeckoLibAnimationState(0f))
            upstream.process(1.0); local.update(0f, GeckoLibAnimationState(0.05f))
            var previous = 1.0
            val differences = mutableListOf<String>()
            for (tick in ticks) {
                upstream.events.clear(); localEvents.clear()
                upstream.process(tick)
                val pose = local.update(((tick - previous) / 20.0).toFloat(), GeckoLibAnimationState((tick / 20.0).toFloat()))
                previous = tick
                val reference = upstream.boneValue("root", "getRotY")
                val actual = (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat()
                if (kotlin.math.abs(reference - actual) > 0.0001f || upstream.events != localEvents)
                    differences += "tick $tick: rotation $reference/$actual; events ${upstream.events}/$localEvents"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @Test
    fun `zero-time event follows the startup transition`() {
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            val sounds = root["animations"][UPSTREAM_WAVE]["sound_effects"] as ObjectNode
            val event = sounds.remove("0.25")
            sounds.set<com.fasterxml.jackson.databind.JsonNode>("0.0", event)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(events = true, editFixture = edit) { upstream, local, _ ->
            val events = mutableListOf<String>()
            local.eventConsumer = { _, event -> events += describe(event) }
            for (tick in listOf(0.0, 1.0, 2.0, 41.0, 42.0)) {
                upstream.events.clear(); events.clear()
                observe(upstream, local, tick)
                assertEquals(upstream.events, events, "events at tick $tick")
            }
        }
    }

    @TestFactory
    fun `event timing across startup transitions matches upstream`() = listOf(0, 2, 5, 10).map { transition ->
        dynamicTest("transition $transition ticks") {
            val edit: (ByteArray) -> ByteArray = { bytes ->
                val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
                val sounds = (root["animations"][UPSTREAM_WAVE] as ObjectNode).putObject("sound_effects")
                for (time in listOf("0.0", "0.1", "0.25", "0.4", "0.5"))
                    sounds.putObject(time).put("effect", "test:at-$time")
                Jackson.MAPPER.writeValueAsBytes(root)
            }
            withControllers(events = true, transitionTicks = transition, editFixture = edit) { upstream, local, _ ->
                val actual = mutableListOf<String>()
                local.eventConsumer = { _, event -> actual += describe(event) }
                val trace = mutableListOf<String>()
                val seen = mutableSetOf<String>()
                for (tick in (0..45).map(Int::toDouble)) {
                    upstream.events.clear(); actual.clear()
                    observe(upstream, local, tick)
                    seen += upstream.events
                    if (upstream.events != actual) trace += "$tick: ${upstream.events}/$actual"
                    if (tick == 3.0 || tick == 12.0 || tick == 42.0) assertEquals(1, local.restore(local.snapshot()))
                }
                assertTrue(seen.containsAll(listOf("SOUND:test:at-0.0", "SOUND:test:at-0.1", "SOUND:test:at-0.25", "SOUND:test:at-0.4", "SOUND:test:at-0.5")), "Reference did not exercise all sounds: $seen")
                assertTrue(trace.isEmpty(), trace.joinToString("; "))
            }
        }
    }

    @Test
    fun `reference event transition and loop boundary contract`() {
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            val clip = root["animations"][UPSTREAM_WAVE] as ObjectNode
            val sounds = clip.putObject("sound_effects")
            for (time in listOf("0.0", "0.1", "0.25", "0.4", "0.5"))
                sounds.putObject(time).put("effect", "test:at-$time")
            clip.remove(listOf("particle_effects", "timeline"))
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(events = true, transitionTicks = 5, editFixture = edit) { upstream, _, _ ->
            val observed = linkedMapOf<Int, List<String>>()
            for (tick in 0..55) {
                upstream.events.clear()
                upstream.process(tick.toDouble())
                if (upstream.events.isNotEmpty()) observed[tick] = upstream.events.toList()
            }
            assertEquals(mapOf(
                5 to listOf("SOUND:test:at-0.0", "SOUND:test:at-0.1", "SOUND:test:at-0.25"),
                8 to listOf("SOUND:test:at-0.4"),
                10 to listOf("SOUND:test:at-0.5"),
                45 to listOf("SOUND:test:at-0.0", "SOUND:test:at-0.1", "SOUND:test:at-0.25"),
                48 to listOf("SOUND:test:at-0.4"),
                50 to listOf("SOUND:test:at-0.5"),
            ), observed)
        }
    }

    @Test
    fun `event identities and payloads agree through two loops`() = withControllers(events = true) { upstream, local, _ ->
        val observed = collectEvents(upstream, local)
        val expected = listOf("SOUND:test:step", "PARTICLE:test:dust:foot:variable.alpha = 1;", "CUSTOM:instruction.one")
        assertEquals(expected + expected, observed.upstream, "upstream event identity and loop delivery")
        assertEquals(observed.upstream, observed.local, "local event identity and loop delivery")
    }

    @TestFactory
    fun `simultaneous event types and instruction arrays match upstream`() = listOf(
        "empty" to emptyList(),
        "single" to listOf("one"),
        "multiple" to listOf("instruction.one", "instruction.two"),
        "punctuation and unicode" to listOf("a,b; [c]", "雪", ""),
    ).map { (label, instructions) -> dynamicTest(label) {
        val edit: (ByteArray) -> ByteArray = { bytes ->
            val root = Jackson.MAPPER.readTree(bytes) as ObjectNode
            val clip = root["animations"][UPSTREAM_WAVE] as ObjectNode
            clip.putObject("sound_effects").putObject("0.25").put("effect", "test:simultaneous")
            clip.putObject("particle_effects").putObject("0.25").apply {
                put("effect", "test:spark"); put("locator", "hand"); put("pre_effect_script", "variable.x = 2;")
            }
            val timeline = clip.putObject("timeline").putArray("0.25")
            instructions.forEach(timeline::add)
            Jackson.MAPPER.writeValueAsBytes(root)
        }
        withControllers(events = true, editFixture = edit) { upstream, local, _ ->
            val actual = mutableListOf<String>()
            local.eventConsumer = { _, event -> actual += describe(event) }
            val observed = mutableListOf<String>()
            for (tick in 0..20) {
                upstream.events.clear(); actual.clear()
                observe(upstream, local, tick.toDouble())
                observed += upstream.events
                assertEquals(upstream.events, actual, "events at tick $tick")
                if (upstream.events.isNotEmpty()) {
                    assertEquals(1, local.restore(local.snapshot()), "restore after simultaneous events")
                }
            }
            assertEquals(3, observed.size, "reference must dispatch all three simultaneous events")
        }
    } }

    @Test
    fun `event delivery times agree through two loops`() = withControllers(events = true) { upstream, local, _ ->
        val observed = collectEvents(upstream, local)
        assertTrue(observed.differences.isEmpty(), observed.differences.joinToString("; "))
    }

    @Test
    fun `events crossed in one update follow upstream dispatch order`() = withControllers(events = true, reverseEvents = true) { upstream, local, _ ->
        val localEvents = mutableListOf<String>()
        local.eventConsumer = { _, event -> localEvents += describe(event) }
        for (tick in listOf(0.0, 1.0)) observe(upstream, local, tick)
        localEvents.clear(); upstream.events.clear()
        observe(upstream, local, 20.0)
        assertEquals(listOf("SOUND:test:step", "PARTICLE:test:dust:foot:variable.alpha = 1;", "CUSTOM:instruction.one"), upstream.events)
        assertEquals(upstream.events, localEvents, "event dispatch order after a skipped interval")
    }

    @Test
    fun `events skipped across a loop boundary follow upstream behavior`() = withControllers(events = true) { upstream, local, _ ->
        val localEvents = mutableListOf<String>()
        local.eventConsumer = { _, event -> localEvents += describe(event) }
        for (tick in listOf(0.0, 1.0)) observe(upstream, local, tick)
        localEvents.clear(); upstream.events.clear()
        observe(upstream, local, 50.0)
        assertEquals(emptyList(), upstream.events, "upstream events on the loop-reset update")
        assertEquals(upstream.events, localEvents, "events after skipping over a loop")
    }

    @Test
    fun `thenPlay respects a looping clip and does not advance the queue`() = withControllers(twoStage = true, firstStageOnce = false) { upstream, local, _ ->
        for (tick in listOf(0.0, 1.0, 20.0, 41.0, 42.0, 80.0, 81.0, 120.0)) {
            val (reference, actual) = observe(upstream, local, tick)
            assertEquals(UPSTREAM_WAVE, reference.clip, "reference at tick $tick")
            assertEquals(reference, actual, "controller at tick $tick")
        }
    }

    /** The queue is observed through real controller updates rather than elapsed-time arithmetic. */
    @TestFactory
    fun `two-stage queue follows upstream cadence`() = listOf(
        "zero transition" to 0,
        "five tick transition" to 5,
    ).map { (label, transition) -> dynamicTest(label) {
        withControllers(transitionTicks = transition, twoStage = true) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            val referenceTrace = mutableListOf<String>()
            for (tick in listOf(0.0, 1.0, 2.0, 5.0, 6.0, 20.0, 40.0, 41.0, 42.0, 45.0, 46.0, 47.0, 50.0, 60.0, 61.0, 62.0, 65.0, 66.0, 67.0, 70.0, 71.0, 72.0, 80.0)) {
                val (reference, actual) = observe(upstream, local, tick)
                referenceTrace += "$tick:${reference.clip}"
                if (reference != actual) differences += "tick $tick: upstream=$reference local=$actual"
            }
            assertTrue(referenceTrace.any { it.endsWith(UPSTREAM_TRIGGER) }, "Reference did not advance to the second stage: $referenceTrace")
            assertTrue(referenceTrace.any { it.endsWith("null") }, "Reference did not stop after the queue: $referenceTrace")
            assertTrue(differences.isEmpty(), "${differences.joinToString("; ")} | reference trace ${referenceTrace.joinToString()}")
        }
    } }

    @TestFactory
    fun `two-stage queue with wait follows upstream updates`() = listOf(
        Triple("sparse zero transition", 0, 1.0),
        Triple("regular zero transition", 0, 1.0),
        Triple("regular transition", 5, 1.0),
        Triple("regular double speed", 0, 2.0),
        Triple("regular transition double speed", 5, 2.0),
    ).map { (label, transition, speed) -> dynamicTest(label) {
        withControllers(twoStage = true, waitTicks = 2, transitionTicks = transition, speed = speed) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            val referenceTrace = mutableListOf<String>()
            val ticks = if (label.startsWith("sparse")) listOf(0.0, 1.0, 20.0, 40.0, 41.0, 42.0, 43.0, 44.0, 45.0, 46.0, 47.0, 60.0, 65.0, 66.0, 67.0, 68.0, 70.0)
                else (0..100).map(Int::toDouble)
            for (tick in ticks) {
                val (reference, actual) = observe(upstream, local, tick)
                referenceTrace += "$tick:${reference.clip}"
                if (reference != actual) differences += "tick $tick: upstream=$reference local=$actual"
            }
            assertTrue(referenceTrace.any { it.endsWith(UPSTREAM_TRIGGER) }, "Reference did not reach the second animation: $referenceTrace")
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    } }

    @Test
    fun `wait stage speed changes and snapshot match upstream`() {
        var speed = 1.0
        withControllers(twoStage = true, waitTicks = 2, speedHandler = { speed }) { upstream, local, _ ->
            val differences = mutableListOf<String>()
            for (tick in (0..80).map(Int::toDouble)) {
                speed = if (tick == 43.0) 0.0 else 1.0
                upstream.setSpeed(speed)
                val (reference, actual) = observe(upstream, local, tick)
                if (tick == 43.0) {
                    assertEquals("internal.wait", reference.clip)
                    assertEquals(1, local.restore(local.snapshot()), "restore during paused wait")
                }
                if (reference != actual) differences += "tick $tick at speed $speed: upstream=$reference local=$actual"
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    }


}
