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
import de.bixilon.minosoft.assets.model.skeletal.expression.SkeletalExpression
import de.bixilon.minosoft.assets.model.skeletal.expression.SkeletalExpressionContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

data class SkeletalBonePose(
    val rotation: Vec3f = Vec3f.EMPTY,
    val translation: Vec3f = Vec3f.EMPTY,
    val scale: Vec3f = Vec3f(1.0f),
    /** Authored Gecko angles before float conversion; absent when blending has discarded precision. */
    val preciseRotationDegrees: List<Double>? = null,
    /** Radian-space transition result, when it differs from converting interpolated degrees. */
    val preciseRotationRadians: List<Double>? = null,
) {
    init {
        require(preciseRotationDegrees == null || (preciseRotationDegrees.size == 3 && preciseRotationDegrees.all(Double::isFinite) &&
            preciseRotationDegrees[0].toFloat() == rotation.x && preciseRotationDegrees[1].toFloat() == rotation.y && preciseRotationDegrees[2].toFloat() == rotation.z)) {
            "Precise rotation must match the sampled float rotation."
        }
        require(preciseRotationRadians == null || (preciseRotationDegrees != null && preciseRotationRadians.size == 3 && preciseRotationRadians.all(Double::isFinite))) {
            "Precise radian rotation requires a finite precise degree rotation."
        }
    }
}

data class SkeletalPose(val bones: Map<String, SkeletalBonePose>) {
    fun blend(target: SkeletalPose, delta: Float): SkeletalPose = blend(target, delta.toDouble())

    fun blend(target: SkeletalPose, delta: Double): SkeletalPose {
        val preciseT = delta.coerceIn(0.0, 1.0)
        val t = preciseT.toFloat()
        val names = bones.keys + target.bones.keys
        return SkeletalPose(names.associateWith { name ->
            val from = bones[name] ?: SkeletalBonePose()
            val to = target.bones[name] ?: SkeletalBonePose()
            val fromPrecise = from.preciseRotationDegrees ?: if (from.rotation == Vec3f.EMPTY) listOf(0.0, 0.0, 0.0) else null
            val toPrecise = to.preciseRotationDegrees ?: if (to.rotation == Vec3f.EMPTY) listOf(0.0, 0.0, 0.0) else null
            val preciseRadians = if (fromPrecise != null && toPrecise != null && (from.preciseRotationDegrees != null || to.preciseRotationDegrees != null)) {
                val source = from.preciseRotationRadians ?: fromPrecise.map { it * Math.PI / 180.0 }
                val destination = to.preciseRotationRadians ?: toPrecise.map { it * Math.PI / 180.0 }
                List(3) { index ->
                    val start = source[index].toFloat().toDouble()
                    start + (destination[index] - start) * preciseT
                }
            } else null
            val preciseRotation = when {
                preciseRadians == null -> null
                preciseT == 0.0 -> fromPrecise
                preciseT == 1.0 -> toPrecise
                else -> preciseRadians.map { it * 180.0 / Math.PI }
            }
            SkeletalBonePose(
                rotation = if (preciseRotation != null) Vec3f(preciseRotation[0].toFloat(), preciseRotation[1].toFloat(), preciseRotation[2].toFloat()) else lerp(from.rotation, to.rotation, t),
                translation = lerp(from.translation, to.translation, t),
                scale = lerp(from.scale, to.scale, t),
                preciseRotationDegrees = preciseRotation,
                preciseRotationRadians = preciseRadians,
            )
        })
    }
}

fun interface SkeletalEasingResolver {
    fun transform(name: String, value: Float, arguments: List<Float>): Float?
}

object SkeletalAnimationEvaluator {
    private val expressions = ConcurrentHashMap<String, SkeletalExpression>()
    private val LEADING_DECIMAL = Regex("(?<![A-Za-z0-9_.])\\.\\d+")

    fun evaluate(
        clip: SkeletalAnimationClip,
        elapsedSeconds: Float,
        expressionContext: SkeletalExpressionContext = SkeletalExpressionContext(),
        easingOverride: String? = null,
        easingResolver: SkeletalEasingResolver? = null,
    ): SkeletalPose {
        return evaluate(clip, elapsedSeconds.toDouble(), expressionContext, easingOverride, easingResolver)
    }

    fun evaluate(
        clip: SkeletalAnimationClip,
        elapsedSeconds: Double,
        expressionContext: SkeletalExpressionContext = SkeletalExpressionContext(),
        easingOverride: String? = null,
        easingResolver: SkeletalEasingResolver? = null,
    ): SkeletalPose {
        require(elapsedSeconds.isFinite()) { "Animation elapsed time must be finite." }
        val time = timeline(clip, elapsedSeconds)
        val bones = clip.channels.mapValues { (_, channels) ->
            var pose = SkeletalBonePose()
            for (channel in channels) {
                var preciseRotation: List<Double>? = null
                val capture = if (channel.target == SkeletalAnimationTarget.ROTATION && clip.geckoExpressionSemantics) ({ value: List<Double> -> preciseRotation = value }) else null
                val value = sample(channel.keyframes, time, expressionContext, easingOverride, easingResolver, clip.easingUsesDestination, clip.geckoExpressionSemantics, capture)
                pose = when (channel.target) {
                    SkeletalAnimationTarget.ROTATION -> pose.copy(rotation = value, preciseRotationDegrees = preciseRotation)
                    SkeletalAnimationTarget.TRANSLATION -> pose.copy(translation = value)
                    SkeletalAnimationTarget.SCALE -> pose.copy(scale = value)
                }
            }
            pose
        }
        return SkeletalPose(bones)
    }

    internal fun timeline(clip: SkeletalAnimationClip, elapsed: Double): Double {
        if (clip.geckoUnboundedDuration) return elapsed.coerceAtLeast(0.0)
        if (clip.lengthSeconds <= 0.0f) return 0.0
        return when (clip.loop) {
            SkeletalAnimationLoop.LOOP -> (elapsed % clip.lengthSeconds).let { if (it < 0.0) it + clip.lengthSeconds else it }
            SkeletalAnimationLoop.ONCE, SkeletalAnimationLoop.HOLD -> elapsed.coerceIn(0.0, clip.lengthSeconds.toDouble())
        }
    }

    private fun sample(
        frames: List<SkeletalAnimationKeyframe>,
        time: Double,
        context: SkeletalExpressionContext,
        easingOverride: String?,
        easingResolver: SkeletalEasingResolver?,
        easingUsesDestination: Boolean,
        geckoExpressionSemantics: Boolean,
        capturePrecise: ((List<Double>) -> Unit)? = null,
    ): Vec3f {
        require(frames.isNotEmpty()) { "Animation channel has no keyframes." }
        fun endpoint(frame: SkeletalAnimationKeyframe): Vec3f {
            if (capturePrecise == null) return value(frame.value, context, geckoExpressionSemantics)
            val precise = preciseValue(frame.value, context, geckoExpressionSemantics)
            capturePrecise(precise)
            return Vec3f(precise[0].toFloat(), precise[1].toFloat(), precise[2].toFloat())
        }
        if (frames.size == 1 || time < frames.first().preciseTimeSeconds || (!easingUsesDestination && time == frames.first().preciseTimeSeconds)) return endpoint(frames.first())
        if (time >= frames.last().preciseTimeSeconds) return endpoint(frames.last())
        val match = frames.binarySearchBy(time) { it.preciseTimeSeconds }
        // The pinned processor starts the next segment at its exact boundary;
        // some easing functions have a nonzero value at the start of a segment.
        val rightIndex = if (match >= 0) match + if (easingUsesDestination) 1 else 0 else -match - 1
        val leftIndex = rightIndex - 1
        val left = frames[leftIndex]
        val right = frames[rightIndex]
        val duration = right.preciseTimeSeconds - left.preciseTimeSeconds
        val preciseDelta = if (duration <= 0.0) 1.0 else if (geckoExpressionSemantics) {
            // Gecko's processor locates and interpolates keyframes in ticks.
            val start = left.preciseTimeSeconds * 20.0
            val end = right.preciseTimeSeconds * 20.0
            if (end <= start) (time - left.preciseTimeSeconds) / duration else (time * 20.0 - start) / (end - start)
        } else (time - left.preciseTimeSeconds) / duration
        var delta = preciseDelta.toFloat()
        val easingFrame = if (easingUsesDestination) right else left
        val easingName = easingOverride ?: easingFrame.easing
        delta = ease(easingName, delta, easingFrame.easingArguments, easingResolver)
        if (easingUsesDestination && (geckoExpressionSemantics ||
                (left.value as? SkeletalVectorValue.Constant)?.precise != null && (right.value as? SkeletalVectorValue.Constant)?.precise != null)) {
            val a = preciseValue(left.value, context, geckoExpressionSemantics)
            val b = preciseValue(right.value, context, geckoExpressionSemantics)
            val t = if (easingName == null || isBuiltInEasing(easingName)) easeDouble(easingName, preciseDelta, easingFrame.easingArguments, null, easingFrame.preciseEasingArguments) else delta.toDouble()
            val result = List(3) { a[it] + (b[it] - a[it]) * t }
            capturePrecise?.invoke(result)
            return Vec3f(result[0].toFloat(), result[1].toFloat(), result[2].toFloat())
        }
        val p1 = value(left.value, context, geckoExpressionSemantics)
        // GeckoLib 4.4.4 skips lerp_mode while baking keyframes; its
        // destination easing still applies independently of that metadata.
        if (!easingUsesDestination && left.interpolation == SkeletalInterpolation.STEP) return p1
        val p2 = value(right.value, context, geckoExpressionSemantics)
        if (easingUsesDestination || left.interpolation != SkeletalInterpolation.CATMULL_ROM) return lerp(p1, p2, delta)
        val p0 = value(frames.getOrElse(leftIndex - 1) { left }.value, context, geckoExpressionSemantics)
        val p3 = value(frames.getOrElse(rightIndex + 1) { right }.value, context, geckoExpressionSemantics)
        return catmull(p0, p1, p2, p3, delta)
    }

    private fun value(value: SkeletalVectorValue, context: SkeletalExpressionContext, gecko: Boolean): Vec3f = when (value) {
        is SkeletalVectorValue.Constant -> value.value
        is SkeletalVectorValue.Expression -> Vec3f(
            expressionComponent(value.components[0], context, gecko),
            expressionComponent(value.components[1], context, gecko),
            expressionComponent(value.components[2], context, gecko),
        )
    }

    private fun expression(source: String) = expressions.computeIfAbsent(source, SkeletalExpression::compile)

    private fun preciseValue(value: SkeletalVectorValue, context: SkeletalExpressionContext, gecko: Boolean): List<Double> = when (value) {
        is SkeletalVectorValue.Constant -> value.precise ?: listOf(value.value.x.toDouble(), value.value.y.toDouble(), value.value.z.toDouble())
        is SkeletalVectorValue.Expression -> value.components.map { expressionComponentDouble(it, context, gecko) }
    }

    /** Returns the expression seen by the bounded GeckoLib 4.4.4 compatibility path. */
    fun geckoCompatibleExpression(source: String): String =
        if (source.trim().toDoubleOrNull() == null) LEADING_DECIMAL.replace(source, "0") else source

    private fun expressionComponent(source: String, context: SkeletalExpressionContext, gecko: Boolean): Float =
        expressionComponentDouble(source, context, gecko).toFloat()

    private fun expressionComponentDouble(source: String, context: SkeletalExpressionContext, gecko: Boolean): Double {
        // The pinned GeckoLib parser accepts a standalone leading decimal as a
        // number but treats it as zero inside the tested compound expressions.
        val compatible = if (gecko) geckoCompatibleExpression(source) else source
        val value = expression(compatible).evaluate(context)
        require(value.isFinite() && value in -Float.MAX_VALUE.toDouble()..Float.MAX_VALUE.toDouble()) {
            "Skeletal vector expression '$source' returned a non-finite or out-of-range value."
        }
        if (compatible != source && value == 0.0) return 0.0
        return value
    }

    internal fun ease(
        name: String?,
        value: Float,
        arguments: List<Float> = emptyList(),
        easingResolver: SkeletalEasingResolver? = null,
    ): Float = easeDouble(name, value.toDouble(), arguments, easingResolver).toFloat().also {
        require(it.isFinite()) { "Skeletal easing '$name' returned a non-finite or out-of-range value." }
    }

    internal fun easeDouble(name: String?, t: Double, arguments: List<Float>, easingResolver: SkeletalEasingResolver?, preciseArguments: List<Double>? = null): Double {
        val argument = preciseArguments?.firstOrNull() ?: arguments.firstOrNull()?.toDouble()
        val key = name?.lowercase() ?: "linear"
        val normalized = key.replace("_", "")
        val result = when (normalized) {
            "linear", "none" -> t
            "step" -> step(t, argument)
            "easeinsine" -> easeIn(t, ::sine)
            "easeoutsine" -> easeOut(t, ::sine)
            "easeinoutsine" -> easeInOut(t, ::sine)
            "easeinquad" -> easeIn(t) { it.pow(2) }
            "easeoutquad" -> easeOut(t) { it.pow(2) }
            "easeinoutquad" -> easeInOut(t) { it.pow(2) }
            "easeincubic" -> easeIn(t) { it.pow(3) }
            "easeoutcubic" -> easeOut(t) { it.pow(3) }
            "easeinoutcubic" -> easeInOut(t) { it.pow(3) }
            "easeinquart" -> easeIn(t) { it.pow(4) }
            "easeoutquart" -> easeOut(t) { it.pow(4) }
            "easeinoutquart" -> easeInOut(t) { it.pow(4) }
            // GeckoLib 4.4.4 registers its ease-in quint transformer with a
            // fourth-power base, while out/in-out use fifth power.
            "easeinquint" -> easeIn(t) { it.pow(4) }
            "easeoutquint" -> easeOut(t) { it.pow(5) }
            "easeinoutquint" -> easeInOut(t) { it.pow(5) }
            "easeinexpo" -> easeIn(t, ::exponential)
            "easeoutexpo" -> easeOut(t, ::exponential)
            "easeinoutexpo" -> easeInOut(t, ::exponential)
            "easeincirc" -> easeIn(t, ::circular)
            "easeoutcirc" -> easeOut(t, ::circular)
            "easeinoutcirc" -> easeInOut(t, ::circular)
            "easeinback" -> easeIn(t) { back(it, argument) }
            "easeoutback" -> easeOut(t) { back(it, argument) }
            "easeinoutback" -> easeInOut(t) { back(it, argument) }
            "easeinelastic" -> easeIn(t) { elastic(it, argument) }
            "easeoutelastic" -> easeOut(t) { elastic(it, argument) }
            "easeinoutelastic" -> easeInOut(t) { elastic(it, argument) }
            "easeinbounce" -> easeIn(t) { bounce(it, argument) }
            "easeoutbounce" -> easeOut(t) { bounce(it, argument) }
            "easeinoutbounce" -> easeInOut(t) { bounce(it, argument) }
            // GeckoLib 4.4.4 exposes this unusual easing in addition to
            // Catmull-Rom channel interpolation. Preserve its exact
            // ease-in-out transformer behavior for adapter compatibility.
            "catmullrom" -> easeInOut(t) { it + 2.0 }
            else -> {
                val custom = easingResolver?.transform(key, t.toFloat(), arguments) ?: return t
                require(custom.isFinite()) { "Custom skeletal easing '$key' returned a non-finite value." }
                return custom.toDouble()
            }
        }
        require(result.isFinite()) { "Skeletal easing '$key' returned a non-finite value." }
        return result
    }

    internal fun isBuiltInEasing(name: String): Boolean {
        return name.lowercase().replace("_", "") in BUILT_IN_EASINGS
    }

    private fun easeIn(value: Double, base: (Double) -> Double) = base(value)
    private fun easeOut(value: Double, base: (Double) -> Double) = 1.0 - base(1.0 - value)
    private fun easeInOut(value: Double, base: (Double) -> Double): Double {
        return if (value < 0.5) base(value * 2.0) / 2.0
        else 1.0 - base((1.0 - value) * 2.0) / 2.0
    }

    private fun sine(value: Double) = 1.0 - cos(value * PI / 2.0)
    private fun exponential(value: Double) = 2.0.pow(10.0 * (value - 1.0))
    private fun circular(value: Double) = 1.0 - sqrt(1.0 - value * value)

    private fun back(value: Double, argument: Double?): Double {
        val amount = argument?.times(1.70158) ?: 1.70158
        return value * value * ((amount + 1.0) * value - amount)
    }

    private fun elastic(value: Double, argument: Double?): Double {
        val amount = argument ?: 1.0
        return 1.0 - cos(value * PI / 2.0).pow(3) * cos(value * amount * PI)
    }

    private fun bounce(value: Double, argument: Double?): Double {
        val amount = argument ?: 0.5
        val amount2 = amount * amount
        val amount3 = amount2 * amount
        return minOf(
            7.5625 * value * value,
            1.0 + 30.25 * amount * (value - 0.5454545617103577).pow(2) - amount,
            1.0 + 121.0 * amount2 * (value - 0.8181818127632141).pow(2) - amount2,
            1.0 + 484.0 * amount3 * (value - 0.9545454382896423).pow(2) - amount3,
        )
    }

    private fun step(value: Double, argument: Double?): Double {
        val steps = (argument ?: 2.0).toInt()
        require(steps in 2..MAX_EASING_STEPS) {
            "Step easing count must be within 2..$MAX_EASING_STEPS."
        }
        if (value < 0.0) return 0.0
        // GeckoLib advances on interior boundary equality, but reaches the
        // last step only above its boundary. Preserve its search arithmetic.
        val size = 1.0 / steps
        val last = (steps - 1) * size
        if (value > last) return last
        var low = 0
        var high = steps - 1
        while (high - low > 1) {
            val middle = low + (high - low) / 2
            if (value >= middle * size) low = middle else high = middle
        }
        return low * size
    }

    private fun catmull(p0: Vec3f, p1: Vec3f, p2: Vec3f, p3: Vec3f, t: Float) = Vec3f(
        catmull(p0.x, p1.x, p2.x, p3.x, t),
        catmull(p0.y, p1.y, p2.y, p3.y, t),
        catmull(p0.z, p1.z, p2.z, p3.z, t),
    )

    private fun catmull(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * ((2.0f * p1) + (-p0 + p2) * t + (2.0f * p0 - 5.0f * p1 + 4.0f * p2 - p3) * t2 + (-p0 + 3.0f * p1 - 3.0f * p2 + p3) * t3)
    }

    private const val MAX_EASING_STEPS = 1_000_000
    private val BUILT_IN_EASINGS = setOf(
        "linear", "none", "step", "catmullrom",
        "easeinsine", "easeoutsine", "easeinoutsine",
        "easeinquad", "easeoutquad", "easeinoutquad",
        "easeincubic", "easeoutcubic", "easeinoutcubic",
        "easeinquart", "easeoutquart", "easeinoutquart",
        "easeinquint", "easeoutquint", "easeinoutquint",
        "easeinexpo", "easeoutexpo", "easeinoutexpo",
        "easeincirc", "easeoutcirc", "easeinoutcirc",
        "easeinback", "easeoutback", "easeinoutback",
        "easeinelastic", "easeoutelastic", "easeinoutelastic",
        "easeinbounce", "easeoutbounce", "easeinoutbounce",
    )
}

private fun lerp(from: Vec3f, to: Vec3f, delta: Float) = Vec3f(
    from.x + (to.x - from.x) * delta,
    from.y + (to.y - from.y) * delta,
    from.z + (to.z - from.z) * delta,
)
