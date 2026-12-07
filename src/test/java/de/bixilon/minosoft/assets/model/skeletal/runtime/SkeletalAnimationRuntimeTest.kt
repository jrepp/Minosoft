/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.skeletal.runtime

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.*
import de.bixilon.minosoft.assets.model.skeletal.expression.SkeletalExpressionContext
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SkeletalAnimationRuntimeTest {

    @Test
    fun `precise Gecko rotation survives blending when both endpoints are known`() {
        val values = listOf(67.8, -23.4, 11.2)
        val bone = SkeletalBonePose(rotation = Vec3f(67.8f, -23.4f, 11.2f), preciseRotationDegrees = values)
        val empty = SkeletalPose(mapOf("root" to SkeletalBonePose()))
        val target = SkeletalPose(mapOf("root" to bone))
        assertEquals(values, empty.blend(target, 1f).bones.getValue("root").preciseRotationDegrees)
        val halfway = empty.blend(target, .5f).bones.getValue("root")
        assertTrue(halfway.preciseRotationRadians != null)
        assertEquals(Vec3f(33.9f, -11.7f, 5.6f), halfway.rotation)
        assertEquals(values, target.blend(empty, 0f).bones.getValue("root").preciseRotationDegrees)
        val unknown = SkeletalPose(mapOf("root" to SkeletalBonePose(rotation = Vec3f(1f, 0f, 0f))))
        assertEquals(null, unknown.blend(target, .5f).bones.getValue("root").preciseRotationDegrees)
        assertFailsWith<IllegalArgumentException> { bone.copy(rotation = Vec3f.EMPTY) }
    }

    @Test
    fun `leading decimal compatibility is scoped to Gecko animation expressions`() {
        val source = clip(frames = listOf(SkeletalAnimationKeyframe(0f, SkeletalVectorValue.Expression(listOf("1 + .3", "-.3", "query.value + 0.3")))))
        val context = SkeletalExpressionContext(mapOf("query.value" to 2.0))
        val standard = SkeletalAnimationEvaluator.evaluate(source, 0f, context).bones.getValue("root").translation
        val gecko = SkeletalAnimationEvaluator.evaluate(source.copy(geckoExpressionSemantics = true), 0f, context).bones.getValue("root").translation
        assertEquals(1.3f, standard.x); assertEquals(1f, gecko.x)
        assertEquals(-0.3f, gecko.y); assertEquals(2.3f, gecko.z)
    }

    @Test
    fun `unbounded Gecko timeline advances without wrapping`() {
        val clip = SkeletalAnimationClip("unbounded", Float.MAX_VALUE, SkeletalAnimationLoop.LOOP, emptyMap(), geckoUnboundedDuration = true)
        assertEquals(0.73, SkeletalAnimationEvaluator.timeline(clip, 0.73))
        assertEquals(0.0, SkeletalAnimationEvaluator.timeline(clip, -1.0))
    }

    @Test
    fun `loop timeline preserves positive decimal time while wrapping negative values`() {
        val animation = SkeletalAnimationClip("loop", 2f, SkeletalAnimationLoop.LOOP, emptyMap())
        assertEquals(0.9, SkeletalAnimationEvaluator.timeline(animation, 0.9))
        assertEquals(1.5, SkeletalAnimationEvaluator.timeline(animation, -0.5))
        assertEquals(0.5, SkeletalAnimationEvaluator.timeline(animation, 2.5))
    }

    @Test
    fun `looped channels interpolate constants and expressions deterministically`() {
        val clip = clip(
            loop = SkeletalAnimationLoop.LOOP,
            frames = listOf(
                SkeletalAnimationKeyframe(0.0f, SkeletalVectorValue.Constant(Vec3f.EMPTY)),
                SkeletalAnimationKeyframe(1.0f, SkeletalVectorValue.Expression(listOf("query.speed * 2", "0", "0"))),
            ),
        )
        val context = SkeletalExpressionContext(mapOf("query.speed" to 4.0))

        assertEquals(4.0f, SkeletalAnimationEvaluator.evaluate(clip, 0.5f, context).bones.getValue("root").translation.x)
        assertEquals(4.0f, SkeletalAnimationEvaluator.evaluate(clip, 1.5f, context).bones.getValue("root").translation.x)
    }

    @Test
    fun `controller transitions from previous pose and rejects unknown clips`() {
        val idle = clip(frames = listOf(SkeletalAnimationKeyframe(0.0f, SkeletalVectorValue.Constant(Vec3f.EMPTY))))
        val moving = clip(frames = listOf(SkeletalAnimationKeyframe(0.0f, SkeletalVectorValue.Constant(Vec3f(10, 0, 0)))))
        val controller = SkeletalAnimationController(mapOf("idle" to idle, "moving" to moving), "idle")

        controller.play("moving", transitionSeconds = 1.0f)
        assertEquals(5.0f, controller.update(0.5f).bones.getValue("root").translation.x)
        assertEquals(10.0f, controller.update(0.5f).bones.getValue("root").translation.x)
    }

    @Test
    fun `non finite animation inputs are rejected before pose evaluation`() {
        assertFailsWith<IllegalArgumentException> {
            SkeletalAnimationClip("invalid", Float.POSITIVE_INFINITY, SkeletalAnimationLoop.HOLD, emptyMap())
        }
        assertFailsWith<IllegalArgumentException> {
            SkeletalAnimationKeyframe(
                Float.POSITIVE_INFINITY,
                SkeletalVectorValue.Constant(Vec3f.EMPTY),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            SkeletalVectorValue.Constant(Vec3f(Float.POSITIVE_INFINITY, 0.0f, 0.0f))
        }
        val expression = clip(
            frames = listOf(
                SkeletalAnimationKeyframe(
                    0.0f,
                    SkeletalVectorValue.Expression(listOf("1e309", "0", "0")),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            SkeletalAnimationEvaluator.evaluate(expression, 0.0f)
        }
    }

    @Test
    fun `Gecko keyframes ignore lerp mode while other skeletal formats retain it`() {
        val frames = listOf(
            SkeletalAnimationKeyframe(0f, SkeletalVectorValue.Constant(Vec3f.EMPTY), SkeletalInterpolation.STEP),
            SkeletalAnimationKeyframe(1f, SkeletalVectorValue.Constant(Vec3f(4f, 0f, 0f))),
        )
        val generic = clip(frames = frames)
        val gecko = generic.copy(easingUsesDestination = true)
        assertEquals(0f, SkeletalAnimationEvaluator.evaluate(generic, 0.5f).bones.getValue("root").translation.x)
        assertEquals(2f, SkeletalAnimationEvaluator.evaluate(gecko, 0.5f).bones.getValue("root").translation.x)
        val curve = clip(frames = listOf(
            frames[0].copy(interpolation = SkeletalInterpolation.CATMULL_ROM),
            frames[1],
            SkeletalAnimationKeyframe(2f, SkeletalVectorValue.Constant(Vec3f.EMPTY)),
        ))
        assertEquals(2.25f, SkeletalAnimationEvaluator.evaluate(curve, 0.5f).bones.getValue("root").translation.x)
        assertEquals(2f, SkeletalAnimationEvaluator.evaluate(curve.copy(easingUsesDestination = true), 0.5f).bones.getValue("root").translation.x)
    }

    @Test
    fun `controller clock and snapshot retain sub-float keyframe boundaries`() {
        val frames = listOf(
            SkeletalAnimationKeyframe(1000f, SkeletalVectorValue.Constant(Vec3f(0f, 2f, 0f)), preciseTimeSeconds = 1000.0),
            SkeletalAnimationKeyframe(1000f, SkeletalVectorValue.Constant(Vec3f(0f, 6f, 0f)), preciseTimeSeconds = 1000.0000001),
            SkeletalAnimationKeyframe(1001f, SkeletalVectorValue.Constant(Vec3f.EMPTY)),
        )
        val animation = clip(frames = frames).copy(easingUsesDestination = true)
        val controller = SkeletalAnimationController(mapOf("test" to animation), "test")
        controller.update(1000.0)
        val halfway = controller.update(0.00000005)
        assertEquals(4f, halfway.bones.getValue("root").translation.y, 0.00001f)
        val restored = SkeletalAnimationController(mapOf("test" to animation))
        assertTrue(restored.restore(controller.snapshot()))
        assertEquals(controller.preciseElapsedSeconds, restored.preciseElapsedSeconds)
        val end = restored.update(0.00000005)
        assertEquals(6f, end.bones.getValue("root").translation.y, 0.00001f)
        val floatInput = SkeletalAnimationController(mapOf("test" to animation), "test")
        floatInput.update(1000f)
        val floatHalfway = floatInput.update(0.00000005f)
        assertEquals(4f, floatHalfway.bones.getValue("root").translation.y, 0.00001f)
    }

    @Test
    fun `built in GeckoLib 4_4_4 easing catalog matches pinned transformers`() {
        val expected = mapOf(
            "linear" to 0.25f,
            "none" to 0.25f,
            "step" to 0.0f,
            "easeinsine" to 0.07612047f,
            "easeoutsine" to 0.38268343f,
            "easeinoutsine" to 0.14644661f,
            "easeinquad" to 0.0625f,
            "easeoutquad" to 0.4375f,
            "easeinoutquad" to 0.125f,
            "easeincubic" to 0.015625f,
            "easeoutcubic" to 0.578125f,
            "easeinoutcubic" to 0.0625f,
            "easeinquart" to 0.00390625f,
            "easeoutquart" to 0.68359375f,
            "easeinoutquart" to 0.03125f,
            "easeinquint" to 0.00390625f,
            "easeoutquint" to 0.7626953f,
            "easeinoutquint" to 0.015625f,
            "easeinexpo" to 0.005524272f,
            "easeoutexpo" to 0.8232233f,
            "easeinoutexpo" to 0.015625f,
            "easeincirc" to 0.031754162f,
            "easeoutcirc" to 0.6614378f,
            "easeinoutcirc" to 0.0669873f,
            "easeinback" to -0.064136565f,
            "easeoutback" to 0.8174097f,
            "easeinoutback" to -0.04384875f,
            "easeinelastic" to 0.44238937f,
            "easeoutelastic" to -0.039628167f,
            "easeinoutelastic" to 0.5f,
            "easeinbounce" to 0.47265625f,
            "easeoutbounce" to 0.10937502f,
            "easeinoutbounce" to 0.265625f,
            "catmullrom" to 1.25f,
        )

        for ((name, value) in expected) {
            assertEquals(value, SkeletalAnimationEvaluator.ease(name, 0.25f), 0.00001f, name)
        }
        assertEquals(-0.14389813f, SkeletalAnimationEvaluator.ease("easeinback", 0.25f, listOf(2.0f)), 0.00001f)
        assertEquals(1.0f, SkeletalAnimationEvaluator.ease("easeinelastic", 0.25f, listOf(2.0f)), 0.00001f)
        assertEquals(0.5f, SkeletalAnimationEvaluator.ease("step", 0.75f, listOf(4.0f)))
        assertEquals(0.0f, SkeletalAnimationEvaluator.ease("step", 0.249f, listOf(4.0f)))
        assertEquals(0.25f, SkeletalAnimationEvaluator.ease("step", 0.25f, listOf(4.0f)))
    }

    private fun clip(
        loop: SkeletalAnimationLoop = SkeletalAnimationLoop.HOLD,
        frames: List<SkeletalAnimationKeyframe>,
    ) = SkeletalAnimationClip(
        name = "test",
        lengthSeconds = frames.maxOfOrNull(SkeletalAnimationKeyframe::timeSeconds) ?: 0.0f,
        loop = loop,
        channels = mapOf("root" to listOf(SkeletalAnimationChannel(SkeletalAnimationTarget.TRANSLATION, frames))),
    )
}
