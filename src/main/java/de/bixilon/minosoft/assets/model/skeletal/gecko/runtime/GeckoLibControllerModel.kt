/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.skeletal.gecko.runtime

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEventType
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationTarget
import de.bixilon.minosoft.assets.model.skeletal.expression.SkeletalExpressionContext
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationController
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationControllerSnapshot
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose
import de.bixilon.minosoft.data.entities.EntityAnimations
import de.bixilon.minosoft.data.registries.identified.ResourceLocation


data class GeckoLibAnimationState(
    val ageSeconds: Float,
    val moving: Boolean = false,
    val data: Map<String, Double> = emptyMap(),
    val animationClockTicks: Double? = null,
) {
    init {
        require(ageSeconds.isFinite() && ageSeconds >= 0.0f) { "GeckoLib animation age must be finite and non-negative." }
        require(data.size <= MAX_STATE_VALUES && data.values.all(Double::isFinite)) { "GeckoLib animation state must contain at most $MAX_STATE_VALUES finite values." }
        require(animationClockTicks == null || animationClockTicks.isFinite() && animationClockTicks >= 0.0) { "GeckoLib animation clock must be finite and non-negative." }
    }

    fun expressionContext(random: () -> Double = { 0.0 }, animationTime: () -> Double = { ageSeconds.toDouble() }) = SkeletalExpressionContext(
        variables = buildMap {
            putAll(data)
            remove("query.anim_time")
            put("query.life_time", ageSeconds.toDouble())
            put("query.is_moving", if (moving) 1.0 else 0.0)
            put("q.is_moving", if (moving) 1.0 else 0.0)
        },
        variableResolver = { name -> when (name) {
            "query.anim_time" -> animationTime()
            "this" -> 0.0
            else -> if (name.startsWith("query.") || name.startsWith("q.")) 0.0 else null
        } },
        random = random,
    )

    companion object {
        fun entityAnimationClockTicks(ageTicks: Int, partialTick: Float): Double {
            require(partialTick.isFinite()) { "GeckoLib entity partial tick must be finite." }
            return ageTicks.coerceAtLeast(0).toDouble() + partialTick.coerceIn(0f, 1f).toDouble()
        }

        fun entityLifetimeSeconds(ageTicks: Int, partialTick: Float): Float = (entityAnimationClockTicks(ageTicks, partialTick) / 20.0).toFloat()
        private const val MAX_STATE_VALUES = 4_096
    }
}

/**
 * Declares one protocol-level tracked-data value required by an adapted
 * controller predicate. Renderers read only declared indices rather than
 * scanning the complete metadata range every frame.
 */
data class GeckoLibTrackedDataInput(
    val name: String,
    val index: Int,
    val defaultValue: Double = 0.0,
) {
    init {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) {
            "GeckoLib tracked-data input names must contain 1..$MAX_NAME_LENGTH characters."
        }
        require(index in 0..MAX_TRACKED_DATA_INDEX) {
            "GeckoLib tracked-data index must be between 0 and $MAX_TRACKED_DATA_INDEX."
        }
        require(defaultValue.isFinite()) {
            "GeckoLib tracked-data default values must be finite."
        }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 256
        const val MAX_TRACKED_DATA_INDEX = 254
    }
}

sealed interface GeckoLibHostStateQuery {
    data class RandomInteger(val bound: Int) : GeckoLibHostStateQuery {
        init {
            require(bound in 1..MAX_RANDOM_BOUND) {
                "GeckoLib host random bound must be within 1..$MAX_RANDOM_BOUND."
            }
        }
    }

    data class EntityType(val identifier: ResourceLocation) : GeckoLibHostStateQuery

    data class NearbyPlayer(
        val range: Double,
        val horizontalExpansion: Double = range,
        val verticalExpansion: Double = range,
    ) : GeckoLibHostStateQuery {
        init {
            require(
                range.isFinite() && range in 0.0..MAX_QUERY_DISTANCE &&
                    horizontalExpansion.isFinite() && horizontalExpansion in 0.0..MAX_QUERY_DISTANCE &&
                    verticalExpansion.isFinite() && verticalExpansion in 0.0..MAX_QUERY_DISTANCE
            ) {
                "GeckoLib nearby-player distances must be finite and within 0..$MAX_QUERY_DISTANCE."
            }
        }
    }

    private companion object {
        const val MAX_RANDOM_BOUND = 1_000_000
        const val MAX_QUERY_DISTANCE = 1_024.0
    }
}

/**
 * Declares one bounded value that must be resolved from the host object or
 * world before a dependent-mod controller predicate runs. The query is an
 * immutable DTO rather than an owner callback, so retained generations cannot
 * invoke replacement adapter code while resolving render state.
 */
data class GeckoLibHostStateInput(
    val name: String,
    val query: GeckoLibHostStateQuery,
    val defaultValue: Double = 0.0,
) {
    init {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) {
            "GeckoLib host-state input names must contain 1..$MAX_NAME_LENGTH characters."
        }
        require(defaultValue.isFinite()) {
            "GeckoLib host-state default values must be finite."
        }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 256
    }
}

object GeckoLibHostEvents {
    fun entityAnimation(animation: EntityAnimations) =
        ResourceLocation("minecraft", "entity_animation/${animation.name.lowercase()}")
}

sealed interface GeckoLibControllerDecision {
    data object Keep : GeckoLibControllerDecision
    data object Stop : GeckoLibControllerDecision
    data class Play(
        val clip: String,
        val transitionSeconds: Float? = null,
        val restart: Boolean = false,
    ) : GeckoLibControllerDecision
    data class PlayRaw(
        val animation: GeckoLibRawAnimation,
        val transitionSeconds: Float? = null,
        val restart: Boolean = false,
    ) : GeckoLibControllerDecision
}

fun interface GeckoLibAnimationPredicate {
    fun decide(state: GeckoLibAnimationState, currentClip: String?): GeckoLibControllerDecision
}

fun interface GeckoLibKeyframeListener {
    fun onEvent(controller: String, event: SkeletalAnimationEvent)
}

data class GeckoLibControllerKeyframeEvent(
    val controller: String,
    val animation: String,
    val animationTimeSeconds: Float,
    val state: GeckoLibAnimationState,
    val keyframe: SkeletalAnimationEvent,
)

fun interface GeckoLibSoundKeyframeHandler {
    fun handle(event: GeckoLibControllerKeyframeEvent)
}

fun interface GeckoLibParticleKeyframeHandler {
    fun handle(event: GeckoLibControllerKeyframeEvent)
}

fun interface GeckoLibCustomInstructionKeyframeHandler {
    fun handle(event: GeckoLibControllerKeyframeEvent)
}

fun interface GeckoLibAnimationSpeedHandler {
    fun speed(state: GeckoLibAnimationState): Double
}

fun interface GeckoLibEasingOverrideHandler {
    fun easing(state: GeckoLibAnimationState): String?
}

enum class GeckoLibLayerBlend {
    REPLACE,
    ADD,
}

data class GeckoLibControllerDefinition(
    val name: String,
    val initialClip: String? = null,
    val transitionSeconds: Float = 0.0f,
    val weight: Float = 1.0f,
    val blend: GeckoLibLayerBlend = GeckoLibLayerBlend.REPLACE,
    val predicate: GeckoLibAnimationPredicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.Keep },
    val keyframeListener: GeckoLibKeyframeListener? = null,
    val soundKeyframeHandler: GeckoLibSoundKeyframeHandler? = null,
    val particleKeyframeHandler: GeckoLibParticleKeyframeHandler? = null,
    val customInstructionKeyframeHandler: GeckoLibCustomInstructionKeyframeHandler? = null,
    val animationSpeedHandler: GeckoLibAnimationSpeedHandler = GeckoLibAnimationSpeedHandler { 1.0 },
    val easingOverrideHandler: GeckoLibEasingOverrideHandler = GeckoLibEasingOverrideHandler { null },
    val triggerableAnimations: Map<String, String> = emptyMap(),
    val triggerableRawAnimations: Map<String, GeckoLibRawAnimation> = emptyMap(),
    val receiveTriggeredAnimations: Boolean = false,
    val trackedDataInputs: List<GeckoLibTrackedDataInput> = emptyList(),
    val hostStateInputs: List<GeckoLibHostStateInput> = emptyList(),
    val eventTriggers: Map<ResourceLocation, String> = emptyMap(),
) {
    init {
        require(name.isNotBlank()) { "GeckoLib controller name must not be blank." }
        require(transitionSeconds.isFinite() && transitionSeconds >= 0.0f) {
            "GeckoLib controller transition must be finite and non-negative."
        }
        require(weight.isFinite() && weight in 0.0f..1.0f) {
            "GeckoLib controller weight must be within 0..1."
        }
        require(triggerableAnimations.size + triggerableRawAnimations.size <= MAX_TRIGGERABLE_ANIMATIONS) {
            "GeckoLib controller exceeds the $MAX_TRIGGERABLE_ANIMATIONS triggerable animation limit."
        }
        require((triggerableAnimations.keys + triggerableRawAnimations.keys).all { it.isNotBlank() && it.length <= MAX_NAME_LENGTH }) {
            "GeckoLib trigger names must contain 1..$MAX_NAME_LENGTH characters."
        }
        require(triggerableAnimations.keys.intersect(triggerableRawAnimations.keys).isEmpty()) {
            "GeckoLib clip and raw-animation triggers must use distinct names."
        }
        require(trackedDataInputs.size <= MAX_TRACKED_DATA_INPUTS) {
            "GeckoLib controller exceeds the $MAX_TRACKED_DATA_INPUTS tracked-data input limit."
        }
        require(trackedDataInputs.map(GeckoLibTrackedDataInput::name).distinct().size == trackedDataInputs.size) {
            "GeckoLib tracked-data input names must be unique per controller."
        }
        require(hostStateInputs.size <= MAX_HOST_STATE_INPUTS) {
            "GeckoLib controller exceeds the $MAX_HOST_STATE_INPUTS host-state input limit."
        }
        require(hostStateInputs.map(GeckoLibHostStateInput::name).distinct().size == hostStateInputs.size) {
            "GeckoLib host-state input names must be unique per controller."
        }
        require(
            trackedDataInputs.map(GeckoLibTrackedDataInput::name).toSet()
                .intersect(hostStateInputs.map(GeckoLibHostStateInput::name).toSet())
                .isEmpty()
        ) {
            "GeckoLib tracked-data and host-state inputs must use distinct names."
        }
        require(eventTriggers.size <= MAX_EVENT_TRIGGERS) {
            "GeckoLib controller exceeds the $MAX_EVENT_TRIGGERS host-event trigger limit."
        }
        require(eventTriggers.values.all { it in triggerableAnimations || it in triggerableRawAnimations }) {
            "GeckoLib host events must reference a trigger declared by the same controller."
        }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 256
        const val MAX_TRIGGERABLE_ANIMATIONS = 4_096
        const val MAX_TRACKED_DATA_INPUTS = 255
        const val MAX_HOST_STATE_INPUTS = 255
        const val MAX_EVENT_TRIGGERS = 4_096
    }
}

sealed interface GeckoLibResumeSnapshot {
    data class Raw(val animation: GeckoLibRawAnimation) : GeckoLibResumeSnapshot
    data class Clip(val animation: String) : GeckoLibResumeSnapshot
}

data class GeckoLibTriggeredSnapshot(
    val resume: GeckoLibResumeSnapshot?,
)

data class GeckoLibQueuedAnimationSnapshot(
    val stages: List<GeckoLibRawAnimationStage>,
    val transitionSeconds: Float,
    val stageIndex: Int,
    val stageStarted: Boolean,
    val waitRemainingSeconds: Float,
    val completedCycles: Int,
    val held: Boolean,
) {
    init {
        require(stages.isNotEmpty()) { "A queued GeckoLib snapshot must contain at least one stage." }
        require(transitionSeconds.isFinite() && transitionSeconds >= 0.0f) {
            "GeckoLib queue snapshot transition must be finite and non-negative."
        }
        require(stageIndex in 0..stages.size) { "GeckoLib queue snapshot stage index is out of bounds." }
        require(waitRemainingSeconds.isFinite() && waitRemainingSeconds >= 0.0f) {
            "GeckoLib queue snapshot wait must be finite and non-negative."
        }
        require(completedCycles >= 0) { "GeckoLib queue snapshot cycles must be non-negative." }
    }
}

enum class GeckoLibStartupPhase { PENDING, TRANSITIONING, RUNNING }

data class GeckoLibControllerLayerSnapshot(
    val controller: SkeletalAnimationControllerSnapshot,
    val triggered: GeckoLibTriggeredSnapshot?,
    val queue: GeckoLibQueuedAnimationSnapshot?,
    val lastPose: SkeletalPose,
    val currentRaw: GeckoLibRawAnimation?,
    val rawFinished: Boolean,
    val forceRawReload: Boolean,
    val unscaledPlaybackSeconds: Double = controller.preciseElapsedSeconds,
    val startupPhase: GeckoLibStartupPhase = GeckoLibStartupPhase.RUNNING,
    val eventOffset: Double = 0.0,
    val animationClockEpochTicks: Double? = null,
    val lastAnimationClockTicks: Double? = null,
    val zeroSpeedStopPending: Boolean = false,
    val resetStartPose: SkeletalPose? = null,
    val resetElapsedTicks: Double = 0.0,
    val resetClip: String? = null,
    val channelTargets: Map<String, Set<SkeletalAnimationTarget>> = emptyMap(),
) {
    init {
        require(resetElapsedTicks.isFinite() && resetElapsedTicks >= 0.0)
        require(!zeroSpeedStopPending || resetStartPose != null)
        require(unscaledPlaybackSeconds.isFinite() && unscaledPlaybackSeconds >= 0.0)
        require(eventOffset.isFinite() && eventOffset in 0.0..Float.MAX_VALUE.toDouble())
        require(animationClockEpochTicks == null || animationClockEpochTicks.isFinite())
        require(lastAnimationClockTicks == null || lastAnimationClockTicks.isFinite() && lastAnimationClockTicks >= 0.0)
    }
}

data class GeckoLibChannelResetSnapshot(val start: SkeletalBonePose, val elapsedTicks: Double, val managedByLayer: Boolean, val removedLayer: Boolean = false) {
    init { require(elapsedTicks.isFinite() && elapsedTicks >= 0.0) }
}

data class GeckoLibControllerSetSnapshot(
    val layers: Map<String, GeckoLibControllerLayerSnapshot>,
    val previousPose: SkeletalPose = SkeletalPose(emptyMap()),
    val previousActiveChannels: Map<String, Set<SkeletalAnimationTarget>> = emptyMap(),
    val channelResets: Map<String, Map<SkeletalAnimationTarget, GeckoLibChannelResetSnapshot>> = emptyMap(),
)

/**
 * Bounded immutable diagnostics for one retained controller layer.
 *
 * This deliberately excludes poses, callbacks, and live controller objects so
 * debug consumers cannot retain an adapter generation or race render updates.
 */
data class GeckoLibControllerInspection(
    val name: String,
    val currentClip: String?,
    val elapsedSeconds: Float,
    val remainingSeconds: Float?,
    val transitionElapsedSeconds: Float,
    val transitionDurationSeconds: Float,
    val triggered: Boolean,
    val queued: Boolean,
    val queueStageIndex: Int?,
    val queueStageCount: Int?,
    val queueCurrentAnimation: String?,
    val queueWaitRemainingSeconds: Float?,
    val completedCycles: Int?,
    val held: Boolean,
    val rawFinished: Boolean,
)

data class GeckoLibControllerSetInspection(
    val controllerCount: Int,
    val controllers: List<GeckoLibControllerInspection>,
) {
    val truncated get() = controllers.size < controllerCount

    companion object {
        val EMPTY = GeckoLibControllerSetInspection(0, emptyList())
    }
}
