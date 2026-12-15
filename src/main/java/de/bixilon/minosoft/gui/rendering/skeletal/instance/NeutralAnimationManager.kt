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

package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.expression.SkeletalExpressionContext
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEasingRegistry
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationController
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import de.bixilon.minosoft.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import kotlin.time.Duration

class NeutralAnimationManager(private val instance: SkeletalInstance) {
    private val controller = SkeletalAnimationController(instance.model.neutralAnimations)
    private val transforms = instance.transform.index()
    private val pendingEvents = mutableListOf<PendingEvent>()
    var expressionContext: SkeletalExpressionContext = SkeletalExpressionContext()
    var eventConsumer: ((String, SkeletalAnimationEvent) -> Unit)? = null

    private val easingRegistry = GeckoLibEasingRegistry
    val current get() = controller.current

    init {
        instance.model.neutralAnimations.keys.singleOrNull()?.let(controller::play)
    }

    fun play(name: String, transitionSeconds: Float = 0.0f, restart: Boolean = false) {
        if (!restart && current == name) return
        val source = controller.pose(expressionContext, easingResolver = easingRegistry)
        controller.play(name, transitionSeconds, restart, transitionSourcePose = source)
    }

    fun draw(delta: Duration) {
        if (current == null) return
        val collect = if (eventConsumer == null) null else event@{ value: SkeletalAnimationEvent ->
            val animation = current ?: return@event
            pendingEvents += PendingEvent(animation, value)
        }
        controller.update(
            delta.inWholeNanoseconds / 1_000_000_000.0f,
            expressionContext,
            collect,
            easingResolver = easingRegistry,
        ).apply(transforms, instance.model.contentIdentity?.format)
    }

    /** Apply a pose at an absolute clip time without advancing playback or dispatching events. */
    fun sampleTimeline(name: String, seconds: Double) {
        require(seconds.isFinite() && seconds >= 0.0) { "Animation sample time must be finite and non-negative." }
        val clip = instance.model.neutralAnimations.getValue(name)
        SkeletalAnimationEvaluator.evaluate(
            clip.copy(geckoUnboundedDuration = true), seconds, expressionContext,
            easingResolver = easingRegistry,
        ).apply(transforms, instance.model.contentIdentity?.format)
    }

    fun dispatchEvents() {
        if (pendingEvents.isEmpty()) return
        val consumer = eventConsumer
        try {
            if (consumer != null) {
                for ((animation, event) in pendingEvents) consumer(animation, event)
            }
        } finally {
            pendingEvents.clear()
        }
    }

    fun clearEvents() {
        pendingEvents.clear()
        eventConsumer = null
    }

    private data class PendingEvent(val animation: String, val event: SkeletalAnimationEvent)
}

internal fun SkeletalPose.apply(
    transforms: Map<String, TransformInstance>,
    format: SkeletalContentFormat? = null,
) {
    for ((bone, pose) in bones) {
        val transform = transforms[bone] ?: transforms[bone.normalizedBoneName()] ?: continue
        val precise = pose.preciseRotationDegrees
        val radians = pose.preciseRotationRadians
        val rotation = if (format?.usesSourceSpaceConvention == true && radians != null) {
            Vec3f(radians[0].toFloat(), (-radians[1]).toFloat(), (-radians[2]).toFloat())
        } else if (format?.usesSourceSpaceConvention == true && precise != null) {
            Vec3f((precise[0] * Math.PI / 180.0).toFloat(), (-precise[1] * Math.PI / 180.0).toFloat(), (-precise[2] * Math.PI / 180.0).toFloat())
        } else if (format?.usesSourceSpaceConvention == true) Vec3f(pose.rotation.x, -pose.rotation.y, -pose.rotation.z).rad else pose.rotation.rad
        val translation = if (format?.usesSourceSpaceConvention == true) Vec3f(pose.translation.x, pose.translation.y, -pose.translation.z) else pose.translation
        transform.recordTranslationPixels(translation)
        transform.recordRotation(rotation)
        transform.recordScale(pose.scale)
        transform.matrix.apply {
            if (format?.usesSourceSpaceConvention == true) {
                // Gecko adds sampled Euler components to the rest pose before rotating.
                clearAssign()
                translateAssign(translation / BLOCK_SIZE)
                translateAssign(transform.pivot)
                rotateGeckoExact(transform.baseRotation + rotation)
                scaleAssign(Vec3f(transform.baseScale.x * pose.scale.x, transform.baseScale.y * pose.scale.y, transform.baseScale.z * pose.scale.z))
                translateAssign(transform.nPivot)
            } else {
                translateAssign(translation / BLOCK_SIZE)
                translateAssign(transform.pivot)
                rotateSkeletalExact(rotation)
                scaleAssign(pose.scale)
                translateAssign(transform.nPivot)
            }
        }
    }
}

internal fun TransformInstance.index(): Map<String, TransformInstance> {
    val result = linkedMapOf<String, TransformInstance>()
    val normalized = linkedMapOf<String, TransformInstance?>()
    fun collect(transform: TransformInstance) {
        for ((name, child) in transform.children) {
            result.putIfAbsent(name, child)
            val normalizedName = name.normalizedBoneName()
            normalized[normalizedName] = when {
                normalizedName !in normalized -> child
                normalized[normalizedName] === child -> child
                else -> null
            }
            collect(child)
        }
    }
    collect(this)
    for ((name, transform) in normalized) {
        if (transform != null) result.putIfAbsent(name, transform)
    }
    return result
}

private fun String.normalizedBoneName(): String = lowercase().filter(Char::isLetterOrDigit)
