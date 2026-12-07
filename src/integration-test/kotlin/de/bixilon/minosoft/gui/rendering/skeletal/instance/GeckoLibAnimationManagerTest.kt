/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationChannel
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEventType
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationKeyframe
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationTarget
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.SkeletalVectorValue
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationSpeedHandler
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibTrackedDataInput
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.milliseconds

@Test(groups = ["skeletal"])
class GeckoLibAnimationManagerTest {
    fun `Gecko instance root rotations retain trigonometric precision`() {
        val identity = SkeletalContentIdentity(ResourceLocation.of("test:geo/precise.geo.json"), SkeletalContentFormat.GECKOLIB, "geometry.precise")
        val model = BakedSkeletalModel(
            mesh = Mesh::class.java.allocate(),
            transform = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()),
            transformCount = 1, animations = emptyMap(), contentIdentity = identity,
        )
        val instance = SkeletalInstance(RenderContext::class.java.allocate(), model, model.transform.instance())
        for (degrees in listOf(45.0, 225.0, 315.0)) {
            val yaw = Math.toRadians(degrees).toFloat()
            instance.update(Vec3f(0f, yaw, 0f))
            // Quaternion half-angle composition can differ from direct trig by
            // a few float ULPs; the pinned JOML comparison checks its rounding.
            assertTrue(kotlin.math.abs(instance.matrix[0, 0] - kotlin.math.cos(yaw)) < 0.0000003f, "Cosine precision at $degrees degrees")
            assertTrue(kotlin.math.abs(instance.matrix[0, 2] - kotlin.math.sin(yaw)) < 0.0000003f, "Sine precision at $degrees degrees")
        }
    }

    fun `binding carries nondefault bone reset to headless and retained managers`() {
        val identity = SkeletalContentIdentity(ResourceLocation.of("test:geo/reset.geo.json"), SkeletalContentFormat.GECKOLIB, "geometry.reset")
        val clip = SkeletalAnimationClip(
            name = "move", lengthSeconds = 1f, loop = SkeletalAnimationLoop.LOOP,
            channels = mapOf("root" to listOf(SkeletalAnimationChannel(SkeletalAnimationTarget.TRANSLATION,
                listOf(SkeletalAnimationKeyframe(0f, SkeletalVectorValue.Constant(Vec3f(8f, 0f, 0f))))))),
        )
        val model = BakedSkeletalModel(
            mesh = Mesh::class.java.allocate(),
            transform = BakedSkeletalTransform(0, Vec3f.EMPTY, mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap()))),
            transformCount = 2, animations = emptyMap(), neutralAnimations = mapOf("move" to clip), contentIdentity = identity,
        )
        var speed = 1.0
        var selectBase = true
        val registration = GeckoLibControllerBindingRegistry.register("reset-test", identity, boneResetTicks = 4.0) {
            listOf(GeckoLibControllerDefinition(name = "main", transitionSeconds = 0.25f,
                predicate = GeckoLibAnimationPredicate { _, _ -> if (selectBase) GeckoLibControllerDecision.Play("move") else GeckoLibControllerDecision.Keep },
                animationSpeedHandler = GeckoLibAnimationSpeedHandler { speed }))
        }
        val headless = requireNotNull(GeckoLibControllerBindingRegistry.createManager(identity, mapOf("move" to clip)))
        try {
            val instance = SkeletalInstance(RenderContext::class.java.allocate(), model, model.transform.instance())
            fun sample(tick: Int): Pair<Float, Float> {
                val delta = if (tick == 0) 0.milliseconds else 50.milliseconds
                val state = GeckoLibAnimationState(tick / 20f, animationClockTicks = tick.toDouble())
                val pose = headless.update(if (tick == 0) 0f else 0.05f, state)
                instance.geckoAnimation.draw(delta, state)
                val position = instance.transform.children.getValue("root").matrix.unsafe * Vec3f.EMPTY
                return pose.bones.getValue("root").translation.x to position.x * 16f
            }
            sample(0); selectBase = false; sample(1)
            val before = sample(2)
            assertTrue(before.first > 0f)
            speed = 0.0
            val stopped = sample(3)
            val oneTick = sample(4)
            assertEquals(stopped.first, before.first, 0.0001f)
            assertEquals(oneTick.first, before.first * 0.75f, 0.0001f)
            assertEquals(oneTick.second, oneTick.first, 0.0001f)
            val snapshot = requireNotNull(instance.geckoAnimation.snapshot())
            val replacement = SkeletalInstance(RenderContext::class.java.allocate(), model, model.transform.instance())
            assertTrue(replacement.geckoAnimation.restore(snapshot))
            replacement.geckoAnimation.draw(50.milliseconds, GeckoLibAnimationState(0.25f, animationClockTicks = 5.0))
            val replacementX = (replacement.transform.children.getValue("root").matrix.unsafe * Vec3f.EMPTY).x * 16f
            assertEquals(replacementX, before.first * 0.5f, 0.0001f)
        } finally {
            headless.close(); registration.close()
        }
    }

    fun `identity binding drives retained transforms defers events and disables on owner close`() {
        val identity = SkeletalContentIdentity(
            ResourceLocation.of("test:geo/retained.geo.json"),
            SkeletalContentFormat.GECKOLIB,
            "geometry.retained_test",
        )
        val event = SkeletalAnimationEvent(0.0f, SkeletalAnimationEventType.SOUND, "test:step")
        val clip = SkeletalAnimationClip(
            name = "move",
            lengthSeconds = 1.0f,
            loop = SkeletalAnimationLoop.LOOP,
            channels = mapOf(
                "root" to listOf(
                    SkeletalAnimationChannel(
                        SkeletalAnimationTarget.TRANSLATION,
                        listOf(
                            SkeletalAnimationKeyframe(
                                0.0f,
                                SkeletalVectorValue.Constant(Vec3f(8.0f, 0.0f, 0.0f)),
                            ),
                        ),
                    ),
                ),
            ),
            events = listOf(event),
        )
        val model = BakedSkeletalModel(
            mesh = Mesh::class.java.allocate(),
            transform = BakedSkeletalTransform(
                id = 0,
                pivot = Vec3f.EMPTY,
                children = mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap())),
            ),
            transformCount = 2,
            animations = emptyMap(),
            neutralAnimations = mapOf("move" to clip),
            contentIdentity = identity,
        )
        val registration = GeckoLibControllerBindingRegistry.register("retained-test", identity) { context ->
            assertEquals(context.animations.keys, setOf("move"))
            listOf(GeckoLibControllerDefinition(name = "main", initialClip = "move"))
        }
        try {
            val instance = SkeletalInstance(
                context = RenderContext::class.java.allocate(),
                model = model,
                transform = model.transform.instance(),
            )
            val received = mutableListOf<Pair<String, SkeletalAnimationEvent>>()
            instance.geckoAnimation.eventConsumer = { animation, value -> received += animation to value }

            assertTrue(instance.geckoAnimation.active)
            instance.geckoAnimation.draw(0.milliseconds, GeckoLibAnimationState(0f))
            instance.geckoAnimation.draw(0.milliseconds, GeckoLibAnimationState(0f))
            instance.geckoAnimation.draw(50.milliseconds, GeckoLibAnimationState(0.05f))
            val inspection = instance.geckoAnimation.inspection
            assertEquals(inspection.controllerCount, 1)
            assertEquals(inspection.controllers.single().name, "main")
            assertEquals(inspection.controllers.single().currentClip, "move")
            assertEquals(inspection.controllers.single().elapsedSeconds, 0.05f)
            val position = instance.transform.children.getValue("root").matrix.unsafe * Vec3f.EMPTY
            assertEquals(position.x, 0.5f, 0.0001f)
            assertEquals(received, emptyList<Pair<String, SkeletalAnimationEvent>>())

            instance.geckoAnimation.dispatchEvents()
            assertEquals(received, listOf("move" to event))

            val snapshot = requireNotNull(instance.geckoAnimation.snapshot())
            val replacement = SkeletalInstance(
                context = RenderContext::class.java.allocate(),
                model = model,
                transform = model.transform.instance(),
            )
            assertTrue(replacement.geckoAnimation.restore(snapshot))
            assertEquals(replacement.geckoAnimation.inspection.controllers.single().elapsedSeconds, 0.05f)
            assertEquals(
                replacement.geckoAnimation.controllers
                    ?.snapshot()
                    ?.layers
                    ?.getValue("main")
                    ?.controller
                    ?.elapsedSeconds,
                0.05f,
            )

            registration.close()
            assertFalse(instance.geckoAnimation.active)
            assertEquals(instance.geckoAnimation.inspection.controllerCount, 0)
            instance.geckoAnimation.draw(50.milliseconds, GeckoLibAnimationState(0.1f))
            assertFalse(
                SkeletalInstance(
                    context = RenderContext::class.java.allocate(),
                    model = model,
                    transform = model.transform.instance(),
                ).geckoAnimation.active,
            )
        } finally {
            registration.close()
        }
    }

    fun `retained render-layer predicate follows entity state and owner lifecycle`() {
        for (invalid in listOf(-0.01f, 1.01f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val failure = runCatching {
                GeckoLibRenderLayerDefinition("invalid", ResourceLocation.of("test:textures/invalid.png"), alphaCutoff = invalid)
            }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException, "Invalid cutoff was accepted: $invalid")
        }
        val identity = SkeletalContentIdentity(
            ResourceLocation.of("test:geo/layered.geo.json"),
            SkeletalContentFormat.GECKOLIB,
            "geometry.layered_test",
        )
        val conflicting = runCatching {
            GeckoLibRenderLayerRegistry.register("conflicting-layer-test", identity, listOf(
                GeckoLibRenderLayerDefinition("a", ResourceLocation.of("test:a.png"), trackedDataInputs = listOf(GeckoLibTrackedDataInput("value", 17))),
                GeckoLibRenderLayerDefinition("b", ResourceLocation.of("test:b.png"), trackedDataInputs = listOf(GeckoLibTrackedDataInput("value", 18))),
            ))
        }.exceptionOrNull()
        assertTrue(conflicting is IllegalArgumentException)
        val registration = GeckoLibRenderLayerRegistry.register(
            "retained-layer-test",
            identity,
            listOf(
                GeckoLibRenderLayerDefinition(
                    name = "moving_glow",
                    texture = ResourceLocation.of("test:textures/entity/moving_glow.png"),
                    alphaCutoff = 0.1f,
                    trackedDataInputs = listOf(GeckoLibTrackedDataInput("test.glow_ticks", 17)),
                    predicate = GeckoLibRenderLayerPredicate { (it.data["test.glow_ticks"] ?: 0.0) > 0.0 },
                ),
            ),
        )
        try {
            val model = BakedSkeletalModel(
                mesh = Mesh::class.java.allocate(),
                transform = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()),
                transformCount = 1,
                animations = emptyMap(),
                contentIdentity = identity,
            )
            val manager = SkeletalInstance(
                context = RenderContext::class.java.allocate(),
                model = model,
                transform = model.transform.instance(),
            ).geckoAnimation

            assertEquals(manager.trackedDataInputs.single().index, 17)
            assertEquals(manager.resolveTrackedData { null }["test.glow_ticks"], 0.0)
            assertEquals(manager.resolveTrackedData { Double.NaN }["test.glow_ticks"], 0.0)
            manager.updateState(GeckoLibAnimationState(0.0f, data = manager.resolveTrackedData { 0 }))
            assertEquals(manager.renderLayer("moving_glow"), null)
            manager.updateState(GeckoLibAnimationState(0.1f, data = manager.resolveTrackedData { index -> if (index == 17) 1 else null }))
            assertEquals(manager.renderLayer("moving_glow")?.name, "moving_glow")
            assertEquals(manager.renderLayer("moving_glow")?.alphaCutoff, 0.1f)

            registration.close()
            assertEquals(manager.renderLayer("moving_glow"), null)
        } finally {
            registration.close()
        }
    }
}
