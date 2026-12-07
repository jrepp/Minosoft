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

/**
 * Source-native controller facade for mods adapted to Minosoft.
 *
 * This API intentionally uses only stable Minosoft DTOs. It does not pretend
 * that classes compiled against GeckoLib/Mojang binaries can link directly.
 * Multiple named controllers evaluate independently, then combine in
 * registration order as replace or additive layers.
 */
class GeckoLibControllerSet(
    private val clips: Map<String, SkeletalAnimationClip>,
    definitions: List<GeckoLibControllerDefinition>,
    private val boneResetTicks: Double = 1.0,
) {
    init { require(boneResetTicks.isFinite() && boneResetTicks > 0.0) }

    var eventConsumer: ((String, SkeletalAnimationEvent) -> Unit)? = null

    val trackedDataInputs: List<GeckoLibTrackedDataInput> = mergeTrackedDataInputs(definitions)
    val hostStateInputs: List<GeckoLibHostStateInput> = mergeHostStateInputs(definitions)

    private val layers = definitions.also {
        require(it.size <= MAX_CONTROLLERS) {
            "GeckoLib controller set exceeds the $MAX_CONTROLLERS controller limit."
        }
    }.map { definition ->
        definition.initialClip?.let {
            require(it in clips) { "Unknown initial GeckoLib animation '$it' for ${definition.name}." }
        }
        for ((trigger, clip) in definition.triggerableAnimations) {
            require(clip in clips) {
                "Unknown GeckoLib animation '$clip' for trigger '$trigger' on ${definition.name}."
            }
        }
        for ((trigger, animation) in definition.triggerableRawAnimations) {
            validateRaw(animation, clips, "trigger '$trigger' on ${definition.name}")
        }
        Layer(definition, SkeletalAnimationController(clips, definition.initialClip))
    }

    init {
        require(definitions.map { it.name }.distinct().size == definitions.size) {
            "GeckoLib controller names must be unique."
        }
        require(
            trackedDataInputs.map(GeckoLibTrackedDataInput::name).toSet()
                .intersect(hostStateInputs.map(GeckoLibHostStateInput::name).toSet())
                .isEmpty()
        ) {
            "GeckoLib tracked-data and host-state inputs must use distinct names across controllers."
        }
    }

    fun resolveTrackedData(reader: (Int) -> Any?): Map<String, Double> {
        if (trackedDataInputs.isEmpty()) return emptyMap()
        return trackedDataInputs.associate { input ->
            val value = when (val raw = reader(input.index)) {
                is Boolean -> if (raw) 1.0 else 0.0
                is Number -> raw.toDouble().takeIf(Double::isFinite)
                else -> null
            } ?: input.defaultValue
            input.name to value
        }
    }

    fun resolveHostState(reader: (GeckoLibHostStateInput) -> Double?): Map<String, Double> {
        if (hostStateInputs.isEmpty()) return emptyMap()
        return hostStateInputs.associate { input ->
            val value = reader(input)?.takeIf(Double::isFinite) ?: input.defaultValue
            input.name to value
        }
    }

    private var activeAnimationClockTicks: Double? = null
    private var previousPose = SkeletalPose(emptyMap())
    private var previousActiveChannels: Map<String, Set<SkeletalAnimationTarget>> = emptyMap()
    private data class ChannelReset(val start: SkeletalBonePose, var elapsedTicks: Double, var managedByLayer: Boolean, val removedLayer: Boolean = false)
    private val channelResets = mutableMapOf<Pair<String, SkeletalAnimationTarget>, ChannelReset>()

    fun update(
        deltaSeconds: Float,
        state: GeckoLibAnimationState,
        random: () -> Double = { 0.0 },
    ): SkeletalPose {
        require(deltaSeconds.isFinite() && deltaSeconds >= 0.0f) {
            "GeckoLib controller delta must be finite and non-negative."
        }
        activeAnimationClockTicks = state.animationClockTicks
        return try { updateInternal(deltaSeconds, state, random) } finally { activeAnimationClockTicks = null }
    }

    private fun updateInternal(deltaSeconds: Float, state: GeckoLibAnimationState, random: () -> Double): SkeletalPose {
        val result = linkedMapOf<String, SkeletalBonePose>()
        val activeChannels = mutableMapOf<String, MutableSet<SkeletalAnimationTarget>>()
        for (layer in layers) {
            val clock = activeAnimationClockTicks
            if (clock == null) {
                layer.animationClockEpochTicks = null
                layer.lastAnimationClockTicks = null
            } else {
                // The entity tick and interpolation fraction can be sampled on
                // different threads. Do not rewind on a transient stale sample.
                val monotonicClock = maxOf(clock, layer.lastAnimationClockTicks ?: clock)
                if (layer.animationClockEpochTicks == null) layer.animationClockEpochTicks = monotonicClock - layer.unscaledPlaybackSeconds * 20.0
                layer.lastAnimationClockTicks = monotonicClock
            }
            val context = state.expressionContext(random) { layer.controller.animationTimeSeconds }
            if (layer.zeroSpeedStopPending) {
                layer.zeroSpeedStopPending = false
                if (layer.triggered != null) {
                    layer.triggered = null
                    layer.forceRawReload = true
                }
                layer.queue = null
                layer.controller.stop(layer.lastPose)
                layer.startupPhase = GeckoLibStartupPhase.RUNNING
                layer.resetElapsedTicks += deltaSeconds.toDouble() * 20.0
                val reset = requireNotNull(layer.resetStartPose).blend(SkeletalPose(emptyMap()), layer.resetElapsedTicks / boneResetTicks)
                combineLayer(result, reset, layer, activeChannels)
                continue
            }
            if (layer.triggered == null || layer.definition.receiveTriggeredAnimations) {
                when (val decision = layer.definition.predicate.decide(state, layer.controller.current.takeUnless { layer.rawFinished })) {
                    GeckoLibControllerDecision.Keep -> Unit
                    GeckoLibControllerDecision.Stop -> {
                        layer.queue = null
                        layer.triggered = null
                        layer.controller.stop(layer.lastPose)
                        layer.rawFinished = layer.currentRaw != null
                    }
                    is GeckoLibControllerDecision.Play -> {
                        require(decision.clip in clips) {
                            "Unknown GeckoLib animation '${decision.clip}' from ${layer.definition.name}."
                        }
                        if (decision.restart || layer.controller.current != decision.clip) {
                            resetPlaybackEpoch(layer)
                            layer.eventOffset = 0.0
                            layer.startupPhase = GeckoLibStartupPhase.PENDING
                        }
                        layer.controller.play(
                            decision.clip,
                            decision.transitionSeconds ?: layer.definition.transitionSeconds,
                            decision.restart,
                            transitionSourcePose = layer.lastPose,
                        )
                        layer.queue = null
                        layer.triggered = null
                        layer.currentRaw = null
                        layer.rawFinished = false
                        layer.forceRawReload = false
                    }
                    is GeckoLibControllerDecision.PlayRaw -> {
                        layer.triggered = null
                        if (result.isNotEmpty() && (decision.restart || layer.forceRawReload || layer.currentRaw != decision.animation))
                            layer.lastPose = SkeletalPose(result.toMap())
                        startQueue(
                            layer,
                            decision.animation,
                            decision.transitionSeconds ?: layer.definition.transitionSeconds,
                            decision.restart,
                        )
                    }
                }
            }
            if (layer.resetStartPose != null) {
                if (layer.controller.current == null) {
                    layer.resetElapsedTicks += deltaSeconds.toDouble() * 20.0
                    val reset = requireNotNull(layer.resetStartPose).blend(SkeletalPose(emptyMap()), layer.resetElapsedTicks / boneResetTicks)
                    combineLayer(result, reset, layer, activeChannels)
                    continue
                }
                layer.resetStartPose = null
                layer.resetClip = null
                layer.resetElapsedTicks = 0.0
            }
            val speed = layer.definition.animationSpeedHandler.speed(state)
            require(speed.isFinite() && speed in 0.0..MAX_ANIMATION_SPEED) {
                "GeckoLib animation speed for ${layer.definition.name} must be finite and within 0..$MAX_ANIMATION_SPEED."
            }
            val easingOverride = layer.definition.easingOverrideHandler.easing(state)
            require(easingOverride == null || easingOverride.isNotBlank() && easingOverride.length <= MAX_EASING_NAME_LENGTH) {
                "GeckoLib easing override for ${layer.definition.name} must contain 1..$MAX_EASING_NAME_LENGTH characters."
            }
            if (layer.rawFinished && layer.queue != null && layer.controller.current != null) {
                val target = unscaledPlaybackTime(layer, deltaSeconds) * speed
                val clip = clips.getValue(requireNotNull(layer.controller.current))
                if (target.toFloat() >= clip.lengthSeconds) {
                    layer.unscaledPlaybackSeconds = unscaledPlaybackTime(layer, deltaSeconds)
                    continue
                }
                // GeckoLib retains the last completed queued animation. If a
                // lower speed moves its clock back inside the clip, processing
                // resumes from that time without rebuilding the whole queue.
                layer.rawFinished = false
                layer.controller.rewindTimeline(0.0)
                layer.controller.clearEventHistory()
            }
            val stage = layer.queue?.let { it.stages.getOrNull(it.stageIndex) }
            if (stage?.isWait == true && layer.startupPhase != GeckoLibStartupPhase.RUNNING) {
                if (layer.startupPhase == GeckoLibStartupPhase.TRANSITIONING) {
                    // The pinned processor resets animated channels on the
                    // first update after the queue selects its wait stage.
                    layer.lastPose = SkeletalPose(layer.lastPose.bones.mapValues { SkeletalBonePose() })
                }
                val transitionTime = unscaledPlaybackTime(layer, deltaSeconds) * speed
                if (layer.startupPhase == GeckoLibStartupPhase.PENDING) {
                    layer.startupPhase = GeckoLibStartupPhase.TRANSITIONING
                    resetPlaybackEpoch(layer)
                } else if (transitionTime >= requireNotNull(layer.queue).transitionSeconds) {
                    layer.startupPhase = GeckoLibStartupPhase.RUNNING
                    resetPlaybackEpoch(layer)
                } else {
                    layer.unscaledPlaybackSeconds = unscaledPlaybackTime(layer, deltaSeconds)
                }
                combineLayer(result, layer.lastPose, layer, activeChannels)
                continue
            }
            if (layer.controller.current != null && layer.startupPhase != GeckoLibStartupPhase.RUNNING && stage?.isWait != true) {
                if (layer.startupPhase == GeckoLibStartupPhase.PENDING) {
                    // An external trigger can arrive before preceding
                    // controllers sample this frame. Use their current pose
                    // as the transition source when this layer starts.
                    val reactivatingReset = stage != null && clips[stage.animation]?.channels?.any { (bone, channels) ->
                        channels.any { channelResets[bone to it.target]?.managedByLayer == false }
                    } == true
                    if ((result.isNotEmpty() || reactivatingReset) && stage != null) {
                        val source = layer.lastPose.bones.toMutableMap()
                        for ((key, reset) in channelResets) {
                            if (reset.managedByLayer) continue
                            val (bone, target) = key
                            val retained = if (reset.elapsedTicks < boneResetTicks) reset.start else SkeletalBonePose()
                            combine(source, SkeletalPose(mapOf(bone to retained)), 1f, GeckoLibLayerBlend.REPLACE, mapOf(bone to setOf(target)))
                        }
                        combine(source, SkeletalPose(result.toMap()), 1f, GeckoLibLayerBlend.REPLACE, activeChannels)
                        layer.lastPose = SkeletalPose(source)
                        layer.controller.play(
                            name = stage.animation,
                            transitionSeconds = layer.controller.transitionDurationSeconds,
                            restart = true,
                            loopOverride = loopOverride(stage),
                            transitionSourcePose = layer.lastPose,
                        )
                    }
                    layer.startupPhase = GeckoLibStartupPhase.TRANSITIONING
                    resetPlaybackEpoch(layer)
                    val pose = preserveTransitionChannels(layer, layer.controller.transitionPose(0.0, context, easingOverride, GeckoLibEasingRegistry))
                    layer.lastPose = pose
                    combineLayer(result, pose, layer, activeChannels)
                    continue
                }
                val transitionTime = unscaledPlaybackTime(layer, deltaSeconds) * speed
                if (speed == 0.0 && layer.controller.transitionDurationSeconds > 0f) {
                    layer.zeroSpeedStopPending = true
                    layer.resetStartPose = SkeletalPose(layer.lastPose.bones.toMap())
                    layer.resetClip = layer.controller.current
                    layer.resetElapsedTicks = 0.0
                    combineLayer(result, layer.lastPose, layer, activeChannels)
                    continue
                }
                if (transitionTime < layer.controller.transitionDurationSeconds) {
                    layer.unscaledPlaybackSeconds = unscaledPlaybackTime(layer, deltaSeconds)
                    val pose = preserveTransitionChannels(layer, layer.controller.transitionPose(transitionTime, context, easingOverride, GeckoLibEasingRegistry))
                    layer.lastPose = pose
                    combineLayer(result, pose, layer, activeChannels)
                    continue
                }
                layer.startupPhase = GeckoLibStartupPhase.RUNNING
                resetPlaybackEpoch(layer)
                if (layer.controller.transitionDurationSeconds > 0f && layer.eventOffset == 0.0)
                    layer.eventOffset = transitionTime
                layer.controller.transitionPose(layer.controller.transitionDurationSeconds.toDouble(), context, easingOverride, GeckoLibEasingRegistry)
                val pose = updateController(layer, 0f, context, state, easingOverride)
                layer.lastPose = pose
                combineLayer(result, pose, layer, activeChannels)
                continue
            }
            val nextUnscaled = unscaledPlaybackTime(layer, deltaSeconds)
            val target = nextUnscaled * speed
            require(target.isFinite() && target <= Float.MAX_VALUE) { "GeckoLib playback time exceeds the supported range." }
            if (stage?.isWait != true && target < layer.controller.preciseElapsedSeconds) layer.controller.rewindTimeline(target)
            val scaledDelta = if (stage?.isWait == true) (deltaSeconds * speed).toFloat()
                else (target - layer.controller.preciseElapsedSeconds).toFloat().coerceAtLeast(0f)
            val epochRevision = layer.playbackEpochRevision
            val pose = if (layer.queue == null) {
                updateController(layer, scaledDelta, context, state, easingOverride, if (clock != null) target else null).also { layer.lastPose = it }
            } else {
                updateQueue(layer, scaledDelta, context, state, easingOverride, target)
            }
            layer.unscaledPlaybackSeconds = if (layer.playbackEpochRevision == epochRevision) nextUnscaled
                else if (layer.startupPhase != GeckoLibStartupPhase.RUNNING) 0.0
                else if (speed > 0.0) layer.controller.preciseElapsedSeconds / speed else 0.0
            combineLayer(result, pose, layer, activeChannels)
        }
        val currentActive = activeChannels.mapValues { it.value.toSet() }
        val layerManagedResets = layers.flatMap { layer ->
            if (layer.resetStartPose == null) emptyList() else {
                val clip = (layer.controller.current ?: layer.resetClip)?.let(clips::get)
                clip?.channels?.flatMap { (bone, channels) -> channels.map { bone to it.target } }.orEmpty()
            }
        }.toSet()
        for ((bone, targets) in previousActiveChannels) for (target in targets) {
            if (target !in currentActive[bone].orEmpty())
                channelResets.putIfAbsent(bone to target, ChannelReset(previousPose.bones[bone] ?: SkeletalBonePose(), 0.0, (bone to target) in layerManagedResets))
        }
        val iterator = channelResets.iterator()
        while (iterator.hasNext()) {
            val (key, reset) = iterator.next()
            val (bone, target) = key
            if (target in currentActive[bone].orEmpty()) { iterator.remove(); continue }
            if (target !in previousActiveChannels[bone].orEmpty())
                reset.elapsedTicks = minOf(boneResetTicks, reset.elapsedTicks + deltaSeconds.toDouble() * 20.0)
            if (key in layerManagedResets && !reset.removedLayer) continue
            reset.managedByLayer = false
            val fraction = (reset.elapsedTicks / boneResetTicks).coerceIn(0.0, 1.0)
            val faded = SkeletalPose(mapOf(bone to reset.start)).blend(SkeletalPose(emptyMap()), fraction)
            combine(result, faded, 1f, GeckoLibLayerBlend.REPLACE, mapOf(bone to setOf(target)))
        }
        previousActiveChannels = currentActive
        return SkeletalPose(result).also { previousPose = it }
    }

    fun current(controller: String): String? {
        val layer = layers.firstOrNull { it.definition.name == controller }
            ?: throw IllegalArgumentException("Unknown GeckoLib controller '$controller'.")
        if (layer.rawFinished || layer.zeroSpeedStopPending) return null
        val stage = layer.queue?.let { it.stages.getOrNull(it.stageIndex) }
        return if (stage?.isWait == true) "internal.wait" else layer.controller.current
    }

    fun trigger(animation: String): Boolean {
        for (layer in layers) {
            if (trigger(layer, animation)) return true
        }
        return false
    }

    fun trigger(controller: String, animation: String): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller } ?: return false
        return trigger(layer, animation)
    }

    fun triggerEvent(event: ResourceLocation): Int {
        var triggered = 0
        for (layer in layers) {
            val animation = layer.definition.eventTriggers[event] ?: continue
            if (trigger(layer, animation)) triggered++
        }
        return triggered
    }

    fun isPlayingTriggeredAnimation(controller: String): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller }
            ?: throw IllegalArgumentException("Unknown GeckoLib controller '$controller'.")
        return layer.triggered != null
    }

    fun isPlayingQueuedAnimation(controller: String): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller }
            ?: throw IllegalArgumentException("Unknown GeckoLib controller '$controller'.")
        return layer.queue != null && !layer.rawFinished
    }

    fun hasAnimationFinished(controller: String): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller }
            ?: throw IllegalArgumentException("Unknown GeckoLib controller '$controller'.")
        return layer.currentRaw != null && layer.rawFinished
    }

    fun currentRawAnimation(controller: String): GeckoLibRawAnimation? {
        val layer = layers.firstOrNull { it.definition.name == controller }
            ?: throw IllegalArgumentException("Unknown GeckoLib controller '$controller'.")
        return layer.currentRaw?.let(GeckoLibRawAnimation::copyOf)
    }

    fun isCurrentAnimation(controller: String, animation: GeckoLibRawAnimation): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller }
            ?: throw IllegalArgumentException("Unknown GeckoLib controller '$controller'.")
        return layer.currentRaw == animation
    }

    fun isCurrentAnimationStage(controller: String, animation: String): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller }
            ?: throw IllegalArgumentException("Unknown GeckoLib controller '$controller'.")
        val queue = layer.queue.takeUnless { layer.rawFinished } ?: return false
        return queue.stages.getOrNull(queue.stageIndex)?.animation == animation
    }

    fun resetCurrentAnimation(controller: String): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller } ?: return false
        layer.forceRawReload = true
        return true
    }

    fun play(
        controller: String,
        animation: GeckoLibRawAnimation,
        transitionSeconds: Float? = null,
        restart: Boolean = false,
    ): Boolean {
        val layer = layers.firstOrNull { it.definition.name == controller } ?: return false
        startQueue(layer, animation, transitionSeconds ?: layer.definition.transitionSeconds, restart)
        return true
    }

    val controllerNames: List<String> get() = layers.map { it.definition.name }

    /**
     * Copies a small read-only controller view for diagnostics and acceptance.
     * The returned DTO never changes when the live controller advances.
     */
    fun inspect(maxControllers: Int = MAX_CONTROLLER_INSPECTIONS): GeckoLibControllerSetInspection {
        require(maxControllers in 0..MAX_CONTROLLER_INSPECTIONS) {
            "GeckoLib controller inspection limit must be within 0..$MAX_CONTROLLER_INSPECTIONS."
        }
        return GeckoLibControllerSetInspection(
            controllerCount = layers.size,
            controllers = layers.take(maxControllers).map { layer ->
                val queue = layer.queue.takeUnless { layer.rawFinished }
                GeckoLibControllerInspection(
                    name = layer.definition.name,
                    currentClip = layer.controller.current.takeUnless { layer.rawFinished },
                    elapsedSeconds = layer.controller.elapsedSeconds,
                    remainingSeconds = layer.controller.remainingSeconds,
                    transitionElapsedSeconds = layer.controller.transitionElapsedSeconds,
                    transitionDurationSeconds = layer.controller.transitionDurationSeconds,
                    triggered = layer.triggered != null,
                    queued = queue != null,
                    queueStageIndex = queue?.stageIndex,
                    queueStageCount = queue?.stages?.size,
                    queueCurrentAnimation = queue?.stages
                        ?.getOrNull(queue.stageIndex)
                        ?.takeUnless(GeckoLibRawAnimationStage::isWait)
                        ?.animation,
                    queueWaitRemainingSeconds = queue
                        ?.takeIf { it.stages.getOrNull(it.stageIndex)?.isWait == true }
                        ?.waitRemainingSeconds,
                    completedCycles = queue?.completedCycles,
                    held = queue?.held == true,
                    rawFinished = layer.rawFinished,
                )
            },
        )
    }

    fun snapshot() = GeckoLibControllerSetSnapshot(
        layers.associate { layer ->
            layer.definition.name to GeckoLibControllerLayerSnapshot(
                controller = layer.controller.snapshot(),
                triggered = layer.triggered?.let { triggered ->
                    GeckoLibTriggeredSnapshot(
                        when (val resume = triggered.resume) {
                            is ResumeAnimation.Raw -> GeckoLibResumeSnapshot.Raw(
                                GeckoLibRawAnimation.copyOf(resume.animation),
                            )
                            is ResumeAnimation.Clip -> GeckoLibResumeSnapshot.Clip(resume.animation)
                            null -> null
                        },
                    )
                },
                queue = layer.queue?.let { queue ->
                    GeckoLibQueuedAnimationSnapshot(
                        stages = queue.stages.toList(),
                        transitionSeconds = queue.transitionSeconds,
                        stageIndex = queue.stageIndex,
                        stageStarted = queue.stageStarted,
                        waitRemainingSeconds = queue.waitRemainingSeconds,
                        completedCycles = queue.completedCycles,
                        held = queue.held,
                    )
                },
                lastPose = SkeletalPose(layer.lastPose.bones.toMap()),
                currentRaw = layer.currentRaw?.let(GeckoLibRawAnimation::copyOf),
                rawFinished = layer.rawFinished,
                forceRawReload = layer.forceRawReload,
                unscaledPlaybackSeconds = layer.unscaledPlaybackSeconds,
                startupPhase = layer.startupPhase,
                eventOffset = layer.eventOffset,
                animationClockEpochTicks = layer.animationClockEpochTicks,
                lastAnimationClockTicks = layer.lastAnimationClockTicks,
                zeroSpeedStopPending = layer.zeroSpeedStopPending,
                resetStartPose = layer.resetStartPose?.let { SkeletalPose(it.bones.toMap()) },
                resetElapsedTicks = layer.resetElapsedTicks,
                resetClip = layer.resetClip,
                channelTargets = (layer.controller.current ?: layer.resetClip)?.let(clips::get)?.channels
                    ?.mapValues { (_, channels) -> channels.map { it.target }.toSet() }.orEmpty(),
            )
        }.toMap(),
        previousPose = SkeletalPose(previousPose.bones.toMap()),
        previousActiveChannels = previousActiveChannels.mapValues { it.value.toSet() },
        channelResets = channelResets.entries.groupBy { it.key.first }.mapValues { (_, entries) ->
            entries.associate { (key, reset) -> key.second to GeckoLibChannelResetSnapshot(reset.start, reset.elapsedTicks, reset.managedByLayer, reset.removedLayer) }
        },
    )

    /**
     * Migrates matching named controllers after a retained model generation
     * swap. Incompatible or removed clips reset only their owning layer.
     *
     * @return number of restored controller layers
     */
    fun restore(snapshot: GeckoLibControllerSetSnapshot): Int {
        var restored = 0
        val restoredNames = mutableSetOf<String>()
        for (layer in layers) {
            val state = snapshot.layers[layer.definition.name] ?: continue
            if (!canRestore(state)) continue
            if (!layer.controller.restore(state.controller)) continue
            layer.triggered = state.triggered?.let { triggered ->
                TriggeredAnimation(
                    when (val resume = triggered.resume) {
                        is GeckoLibResumeSnapshot.Raw -> ResumeAnimation.Raw(
                            GeckoLibRawAnimation.copyOf(resume.animation),
                        )
                        is GeckoLibResumeSnapshot.Clip -> ResumeAnimation.Clip(resume.animation)
                        null -> null
                    },
                )
            }
            layer.queue = state.queue?.let { queue ->
                QueuedAnimation(
                    stages = queue.stages.toList(),
                    transitionSeconds = queue.transitionSeconds,
                    stageIndex = queue.stageIndex,
                    stageStarted = queue.stageStarted,
                    waitRemainingSeconds = queue.waitRemainingSeconds,
                    completedCycles = queue.completedCycles,
                    held = queue.held,
                )
            }
            layer.lastPose = SkeletalPose(state.lastPose.bones.toMap())
            layer.currentRaw = state.currentRaw?.let(GeckoLibRawAnimation::copyOf)
            layer.rawFinished = state.rawFinished
            layer.forceRawReload = state.forceRawReload
            layer.unscaledPlaybackSeconds = state.unscaledPlaybackSeconds
            layer.startupPhase = state.startupPhase
            layer.eventOffset = state.eventOffset
            layer.animationClockEpochTicks = state.animationClockEpochTicks
            layer.lastAnimationClockTicks = state.lastAnimationClockTicks
            layer.zeroSpeedStopPending = state.zeroSpeedStopPending
            layer.resetStartPose = state.resetStartPose?.let { SkeletalPose(it.bones.toMap()) }
            layer.resetElapsedTicks = state.resetElapsedTicks
            layer.resetClip = state.resetClip
            restored++
            restoredNames += layer.definition.name
        }
        channelResets.clear()
        if (restored > 0) {
            previousPose = SkeletalPose(snapshot.previousPose.bones.toMap())
            previousActiveChannels = snapshot.previousActiveChannels.mapValues { it.value.toSet() }
            snapshot.channelResets.forEach { (bone, resets) -> resets.forEach { (target, reset) ->
                channelResets[bone to target] = ChannelReset(reset.start, reset.elapsedTicks, reset.managedByLayer, reset.removedLayer)
            } }
            // The reference keeps the last shared bone snapshot when a
            // controller disappears, then resets its abandoned channels.
            val removedTargets = mutableMapOf<String, MutableSet<SkeletalAnimationTarget>>()
            for ((name, state) in snapshot.layers) {
                if (name in restoredNames) continue
                val targets = state.channelTargets.ifEmpty {
                    (state.controller.current ?: state.resetClip)?.let(clips::get)?.channels
                        ?.mapValues { (_, channels) -> channels.map { it.target }.toSet() }.orEmpty()
                }
                for ((bone, channels) in targets) for (target in channels) {
                    if (target in previousActiveChannels[bone].orEmpty()) {
                        channelResets[bone to target] = ChannelReset(previousPose.bones[bone] ?: SkeletalBonePose(), 0.0, false, true)
                        removedTargets.getOrPut(bone) { mutableSetOf() }.add(target)
                    }
                }
            }
            if (removedTargets.isNotEmpty()) for (layer in layers) {
                if (layer.definition.name !in restoredNames || layer.startupPhase != GeckoLibStartupPhase.TRANSITIONING) continue
                val current = layer.controller.snapshot()
                val clip = current.current?.let(clips::get) ?: continue
                val mask = clip.channels.mapValues { (bone, channels) ->
                    channels.map { it.target }.toSet().intersect(removedTargets[bone].orEmpty())
                }
                val source = current.previousPose.bones.toMutableMap()
                combine(source, previousPose, 1f, GeckoLibLayerBlend.REPLACE, mask)
                check(layer.controller.restore(current.copy(previousPose = SkeletalPose(source))))
            }
        } else {
            previousPose = SkeletalPose(emptyMap())
            previousActiveChannels = emptyMap()
        }
        return restored
    }

    private fun canRestore(snapshot: GeckoLibControllerLayerSnapshot): Boolean {
        if (snapshot.controller.current != null && snapshot.controller.current !in clips) return false
        if (snapshot.resetClip != null && snapshot.resetClip !in clips) return false
        val rawAnimations = listOfNotNull(snapshot.currentRaw)
        try {
            rawAnimations.forEach { validateRaw(it, clips, "controller migration") }
        } catch (_: IllegalArgumentException) {
            return false
        }
        val queue = snapshot.queue ?: return true
        if (queue.stageIndex !in 0..queue.stages.size) return false
        for (stage in queue.stages) {
            if (stage.isWait) continue
            if (stage.animation !in clips) return false
            if (stage.customLoopType != null && !GeckoLibLoopTypeRegistry.contains(stage.customLoopType)) return false
        }
        return true
    }

    private fun combineLayer(result: MutableMap<String, SkeletalBonePose>, pose: SkeletalPose, layer: Layer,
                             activeChannels: MutableMap<String, MutableSet<SkeletalAnimationTarget>>) {
        val resetting = layer.resetStartPose != null
        val clip = (layer.controller.current ?: layer.resetClip)?.let(clips::get)
        val targets = clip?.channels?.mapValues { (_, channels) -> channels.map { it.target }.toSet() }
        val mask = when {
            targets == null -> null
            resetting -> targets.mapValues { (name, values) -> values - activeChannels[name].orEmpty() }
            result.isEmpty() -> null
            else -> targets
        }
        combine(result, pose, layer.definition.weight, layer.definition.blend, mask)
        if (!resetting && layer.controller.current != null && layer.definition.weight > 0f)
            targets?.forEach { (name, values) -> activeChannels.getOrPut(name) { mutableSetOf() }.addAll(values) }
    }

    private fun trigger(layer: Layer, animation: String): Boolean {
        val raw = layer.definition.triggerableRawAnimations[animation]
            ?: layer.definition.triggerableAnimations[animation]?.let {
                GeckoLibRawAnimation.begin().thenPlay(it)
            }
            ?: return false
        // A repeat trigger during the pending stop leaves that stop intact.
        if (layer.zeroSpeedStopPending && layer.triggered != null && layer.currentRaw == raw) return true
        layer.zeroSpeedStopPending = false
        layer.resetStartPose = null
        layer.resetClip = null
        layer.resetElapsedTicks = 0.0
        val resume = layer.triggered?.resume ?: when {
            layer.currentRaw != null -> ResumeAnimation.Raw(GeckoLibRawAnimation.copyOf(layer.currentRaw!!))
            layer.controller.current != null -> ResumeAnimation.Clip(layer.controller.current!!)
            else -> null
        }
        startQueue(layer, raw, layer.definition.transitionSeconds, restart = true)
        layer.triggered = TriggeredAnimation(resume)
        return true
    }

    private fun startQueue(
        layer: Layer,
        animation: GeckoLibRawAnimation,
        transitionSeconds: Float,
        restart: Boolean,
    ) {
        require(transitionSeconds.isFinite() && transitionSeconds >= 0.0f) {
            "GeckoLib raw animation transition must be finite and non-negative."
        }
        validateRaw(animation, clips, "controller ${layer.definition.name}")
        val stages = animation.stages
        require(stages.isNotEmpty()) { "GeckoLib raw animation must contain at least one stage." }
        if (!restart && !layer.forceRawReload && layer.currentRaw == animation) return
        val snapshot = GeckoLibRawAnimation.copyOf(animation)
        layer.currentRaw = snapshot
        layer.rawFinished = false
        layer.forceRawReload = false
        layer.queue = QueuedAnimation(snapshot.stages, transitionSeconds)
        layer.startupPhase = GeckoLibStartupPhase.PENDING
        beginStage(layer, layer.queue!!)
    }

    /** GeckoLib keeps the preceding values for channels absent from a transitioning clip. */
    private fun preserveTransitionChannels(layer: Layer, pose: SkeletalPose): SkeletalPose {
        val clip = layer.controller.current?.let(clips::get) ?: return pose
        if (layer.lastPose.bones.isEmpty()) return pose
        val names = layer.lastPose.bones.keys + pose.bones.keys
        return SkeletalPose(names.associateWith { name ->
            val previous = layer.lastPose.bones[name] ?: SkeletalBonePose()
            val sampled = pose.bones[name] ?: SkeletalBonePose()
            val targets = clip.channels[name].orEmpty().map { it.target }.toSet()
            SkeletalBonePose(
                rotation = if (SkeletalAnimationTarget.ROTATION in targets) sampled.rotation else previous.rotation,
                translation = if (SkeletalAnimationTarget.TRANSLATION in targets) sampled.translation else previous.translation,
                scale = if (SkeletalAnimationTarget.SCALE in targets) sampled.scale else previous.scale,
                preciseRotationDegrees = if (SkeletalAnimationTarget.ROTATION in targets) sampled.preciseRotationDegrees else previous.preciseRotationDegrees,
                preciseRotationRadians = if (SkeletalAnimationTarget.ROTATION in targets) sampled.preciseRotationRadians else previous.preciseRotationRadians,
            )
        })
    }

    private fun updateQueue(
        layer: Layer,
        deltaSeconds: Float,
        context: SkeletalExpressionContext,
        state: GeckoLibAnimationState,
        easingOverride: String?,
        waitTime: Double,
    ): SkeletalPose {
        val remaining = deltaSeconds
        var pose = layer.lastPose
        var advances = 0
        while (true) {
            require(++advances <= MAX_STAGE_ADVANCES_PER_UPDATE) {
                "GeckoLib raw animation advanced too many stages in one update."
            }
            val queue = layer.queue ?: return pose
            if (queue.held) return pose
            if (queue.stageIndex >= queue.stages.size) {
                finishQueue(layer, queue)
                return pose
            }
            val stage = queue.stages[queue.stageIndex]
            if (!queue.stageStarted) beginStage(layer, queue)
            if (stage.isWait) {
                val duration = stage.additionalTicks / TICKS_PER_SECOND
                queue.waitRemainingSeconds = (duration.toDouble() - waitTime).coerceAtLeast(0.0).toFloat()
                if (waitTime.toFloat() < duration) return pose
                queue.stageIndex++
                queue.stageStarted = false
                if (queue.stageIndex >= queue.stages.size) finishQueue(layer, queue)
                else {
                    beginStage(layer, queue)
                    layer.startupPhase = GeckoLibStartupPhase.TRANSITIONING
                    // The reference dispatches the next stage's crossed
                    // keyframes on the update that completes the wait, before
                    // its pose transition is sampled on subsequent updates.
                    layer.eventOffset = queue.transitionSeconds.toDouble()
                    updateController(layer, 0f, context, state, easingOverride)
                }
                return pose
            }

            val stageRemaining = layer.controller.remainingSeconds
            if (stageRemaining == null || !layer.controller.wouldFinishAfter(remaining)) {
                pose = updateController(layer, remaining, context, state, easingOverride, if (activeAnimationClockTicks != null) waitTime else null)
                layer.lastPose = pose
                return pose
            }

            // GeckoLib processes at most one completed stage per update. It
            // does not sample the finished clip's terminal pose or carry the
            // frame's overshoot into the next stage.
            queue.completedCycles++
            when (loopDecision(layer, queue, stage, state)) {
                GeckoLibLoopDecision.REPEAT -> {
                    queue.stageStarted = false
                    beginStage(layer, queue)
                    pose = updateController(layer, 0f, context, state, easingOverride)
                    layer.lastPose = pose
                    return pose
                }
                GeckoLibLoopDecision.HOLD -> {
                    queue.held = true
                    return pose
                }
                GeckoLibLoopDecision.ADVANCE -> {
                    queue.stageIndex++
                    queue.stageStarted = false
                    queue.completedCycles = 0
                    if (queue.stageIndex >= queue.stages.size) {
                        finishQueue(layer, queue)
                        return pose
                    }
                    beginStage(layer, queue)
                    layer.startupPhase = GeckoLibStartupPhase.TRANSITIONING
                    if (!queue.stages[queue.stageIndex].isWait) {
                        pose = updateController(layer, 0f, context, state, easingOverride)
                        layer.lastPose = pose
                    }
                    return pose
                }
            }
        }
    }

    private fun beginStage(layer: Layer, queue: QueuedAnimation) {
        val stage = queue.stages.getOrNull(queue.stageIndex) ?: return
        queue.stageStarted = true
        resetPlaybackEpoch(layer)
        layer.eventOffset = 0.0
        if (stage.isWait) {
            queue.waitRemainingSeconds = stage.additionalTicks / TICKS_PER_SECOND
            return
        }
        layer.controller.play(
            name = stage.animation,
            transitionSeconds = queue.transitionSeconds,
            restart = true,
            loopOverride = loopOverride(stage),
            transitionSourcePose = layer.lastPose,
        )
    }

    private fun finishQueue(layer: Layer, queue: QueuedAnimation) {
        if (layer.queue !== queue) return
        layer.rawFinished = true
        val finalStage = queue.stages.lastOrNull()
        if (layer.triggered == null && finalStage != null && !finalStage.isWait && layer.controller.current != null) {
            queue.stageIndex = queue.stages.lastIndex
            queue.stageStarted = true
            return
        }
        layer.queue = null
        if (layer.triggered != null) {
            // GeckoLib clears the completed trigger and asks its normal
            // predicate what to play on the next process call. It does not
            // automatically restart the animation that was preempted.
            layer.triggered = null
            layer.forceRawReload = true
        }
        layer.controller.stop(layer.lastPose)
    }

    private fun loopOverride(stage: GeckoLibRawAnimationStage): de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop? {
        if (stage.customLoopType != null) return de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.ONCE
        if (stage.loopType == GeckoLibRawLoopType.DEFAULT && clips.getValue(stage.animation).sourceLoopType != null) {
            return de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.ONCE
        }
        return stage.loopType.skeletalLoop()
    }

    private fun loopDecision(
        layer: Layer,
        queue: QueuedAnimation,
        stage: GeckoLibRawAnimationStage,
        state: GeckoLibAnimationState,
    ): GeckoLibLoopDecision {
        val custom = stage.customLoopType
            ?: clips.getValue(stage.animation).sourceLoopType?.takeIf { stage.loopType == GeckoLibRawLoopType.DEFAULT }
        if (custom != null) {
            return GeckoLibLoopTypeRegistry.decide(
                custom,
                GeckoLibLoopContext(
                    controller = layer.definition.name,
                    animation = stage.animation,
                    state = state,
                    completedCycles = queue.completedCycles,
                ),
            ) ?: GeckoLibLoopDecision.ADVANCE
        }
        return when (stage.loopType) {
            GeckoLibRawLoopType.PLAY_ONCE -> GeckoLibLoopDecision.ADVANCE
            GeckoLibRawLoopType.HOLD_ON_LAST_FRAME -> GeckoLibLoopDecision.HOLD
            GeckoLibRawLoopType.LOOP -> GeckoLibLoopDecision.REPEAT
            GeckoLibRawLoopType.DEFAULT -> when (clips.getValue(stage.animation).loop) {
                de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.ONCE -> GeckoLibLoopDecision.ADVANCE
                de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.LOOP -> GeckoLibLoopDecision.REPEAT
                de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.HOLD -> GeckoLibLoopDecision.HOLD
            }
        }
    }

    private fun updateController(
        layer: Layer,
        deltaSeconds: Float,
        context: SkeletalExpressionContext,
        state: GeckoLibAnimationState,
        easingOverride: String?,
        preciseLoopTime: Double? = null,
    ): SkeletalPose {
        val pending = mutableListOf<GeckoLibControllerKeyframeEvent>()
        val current = layer.controller.current?.let(clips::get)
        val resetsLoop = current != null && layer.controller.activeLoop == de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.LOOP &&
            // The controller receives Float frame deltas. Compare at that same
            // precision so accumulated rounding cannot postpone an exact loop
            // boundary until a later speed change or pause has occurred.
            current.lengthSeconds > 0f && if (preciseLoopTime != null) preciseLoopTime >= current.lengthSeconds.toDouble()
                else (layer.controller.preciseElapsedSeconds + deltaSeconds).toFloat() >= current.lengthSeconds
        if (resetsLoop) {
            layer.controller.resetLoopTimeline()
            resetPlaybackEpoch(layer)
        }
        var eventTime = (layer.controller.preciseElapsedSeconds + (if (resetsLoop) 0.0 else deltaSeconds.toDouble()) + layer.eventOffset).toFloat().toDouble()
        if (current != null && layer.controller.activeLoop == de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.LOOP && current.lengthSeconds > 0f)
            eventTime = minOf(eventTime, Math.nextDown(current.lengthSeconds).toDouble())
        val poseDelta = if (resetsLoop) 0.0 else preciseLoopTime?.let { (it - layer.controller.preciseElapsedSeconds).coerceAtLeast(0.0) } ?: deltaSeconds.toDouble()
        val pose = layer.controller.update(
            deltaSeconds = poseDelta,
            context = context,
            eventConsumer = { keyframe ->
                pending += GeckoLibControllerKeyframeEvent(
                    controller = layer.definition.name,
                    animation = layer.controller.current.orEmpty(),
                    animationTimeSeconds = layer.controller.elapsedSeconds,
                    state = state,
                    keyframe = keyframe,
                )
            },
            easingOverride = easingOverride,
            easingResolver = GeckoLibEasingRegistry,
            eventTime = eventTime,
        )
        // GeckoLib dispatches the sound, particle and instruction tracks in
        // that order when a single update crosses multiple keyframes.
        pending.sortedBy { it.keyframe.type.ordinal }.forEach { dispatch(layer, it) }
        return pose
    }

    private fun resetPlaybackEpoch(layer: Layer) {
        layer.unscaledPlaybackSeconds = 0.0
        layer.animationClockEpochTicks = if (activeAnimationClockTicks == null) null else layer.lastAnimationClockTicks
        layer.playbackEpochRevision++
    }

    private fun unscaledPlaybackTime(layer: Layer, deltaSeconds: Float): Double {
        if (activeAnimationClockTicks == null) return layer.unscaledPlaybackSeconds + deltaSeconds.toDouble()
        val clock = requireNotNull(layer.lastAnimationClockTicks)
        val epoch = requireNotNull(layer.animationClockEpochTicks)
        return ((clock - epoch) / 20.0).coerceAtLeast(0.0)
    }

    private fun dispatch(layer: Layer, event: GeckoLibControllerKeyframeEvent) {
        val definition = layer.definition
        val keyframe = event.keyframe
        definition.keyframeListener?.onEvent(definition.name, keyframe)
        when (keyframe.type) {
            SkeletalAnimationEventType.SOUND -> definition.soundKeyframeHandler?.handle(event)
            SkeletalAnimationEventType.PARTICLE -> definition.particleKeyframeHandler?.handle(event)
            SkeletalAnimationEventType.CUSTOM_INSTRUCTION -> definition.customInstructionKeyframeHandler?.handle(event)
        }
        eventConsumer?.invoke(event.animation, keyframe)
    }

    private data class Layer(
        val definition: GeckoLibControllerDefinition,
        val controller: SkeletalAnimationController,
        var triggered: TriggeredAnimation? = null,
        var queue: QueuedAnimation? = null,
        var lastPose: SkeletalPose = SkeletalPose(emptyMap()),
        var currentRaw: GeckoLibRawAnimation? = null,
        var rawFinished: Boolean = false,
        var forceRawReload: Boolean = false,
        var unscaledPlaybackSeconds: Double = 0.0,
        var animationClockEpochTicks: Double? = null,
        var lastAnimationClockTicks: Double? = null,
        var playbackEpochRevision: Long = 0,
        var eventOffset: Double = 0.0,
        var startupPhase: GeckoLibStartupPhase = if (definition.initialClip != null) GeckoLibStartupPhase.PENDING else GeckoLibStartupPhase.RUNNING,
        var zeroSpeedStopPending: Boolean = false,
        var resetStartPose: SkeletalPose? = null,
        var resetElapsedTicks: Double = 0.0,
        var resetClip: String? = null,
    )

    private data class TriggeredAnimation(
        val resume: ResumeAnimation?,
    )

    private sealed interface ResumeAnimation {
        data class Raw(val animation: GeckoLibRawAnimation) : ResumeAnimation
        data class Clip(val animation: String) : ResumeAnimation
    }

    private data class QueuedAnimation(
        val stages: List<GeckoLibRawAnimationStage>,
        val transitionSeconds: Float,
        var stageIndex: Int = 0,
        var stageStarted: Boolean = false,
        var waitRemainingSeconds: Float = 0.0f,
        var completedCycles: Int = 0,
        var held: Boolean = false,
    )

    private companion object {
        const val MAX_CONTROLLERS = 1_024
        const val MAX_ANIMATION_SPEED = 1_024.0
        const val MAX_EASING_NAME_LENGTH = 256
        const val MAX_STAGE_ADVANCES_PER_UPDATE = 16_384
        const val MAX_CONTROLLER_INSPECTIONS = 64
        const val TICKS_PER_SECOND = 20.0f
    }
}

private fun mergeTrackedDataInputs(
    definitions: List<GeckoLibControllerDefinition>,
): List<GeckoLibTrackedDataInput> {
    val inputs = linkedMapOf<String, GeckoLibTrackedDataInput>()
    for (definition in definitions) {
        for (input in definition.trackedDataInputs) {
            val previous = inputs.putIfAbsent(input.name, input)
            require(previous == null || previous == input) {
                "Conflicting GeckoLib tracked-data input '${input.name}' across controllers."
            }
        }
    }
    require(inputs.size <= 255) {
        "GeckoLib controller set exceeds the 255 tracked-data input limit."
    }
    return inputs.values.toList()
}

private fun mergeHostStateInputs(
    definitions: List<GeckoLibControllerDefinition>,
): List<GeckoLibHostStateInput> {
    val inputs = linkedMapOf<String, GeckoLibHostStateInput>()
    for (definition in definitions) {
        for (input in definition.hostStateInputs) {
            val previous = inputs.putIfAbsent(input.name, input)
            require(previous == null || previous == input) {
                "Conflicting GeckoLib host-state input '${input.name}' across controllers."
            }
        }
    }
    require(inputs.size <= 255) {
        "GeckoLib controller set exceeds the 255 host-state input limit."
    }
    return inputs.values.toList()
}

private fun validateRaw(
    animation: GeckoLibRawAnimation,
    clips: Map<String, SkeletalAnimationClip>,
    owner: String,
) {
    for (stage in animation.stages) {
        if (!stage.isWait) {
            require(stage.animation in clips) {
                "Unknown GeckoLib animation '${stage.animation}' in $owner."
            }
            require(stage.customLoopType == null || GeckoLibLoopTypeRegistry.contains(stage.customLoopType)) {
                "Unknown GeckoLib loop type '${stage.customLoopType}' in $owner."
            }
        }
    }
}

private fun GeckoLibRawLoopType.skeletalLoop(): de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop? {
    return when (this) {
        GeckoLibRawLoopType.DEFAULT -> null
        GeckoLibRawLoopType.PLAY_ONCE -> de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.ONCE
        GeckoLibRawLoopType.HOLD_ON_LAST_FRAME -> de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.HOLD
        GeckoLibRawLoopType.LOOP -> de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationLoop.LOOP
    }
}

private fun combine(
    base: MutableMap<String, SkeletalBonePose>,
    layer: SkeletalPose,
    weight: Float,
    blend: GeckoLibLayerBlend,
    mask: Map<String, Set<SkeletalAnimationTarget>>?,
): Unit {
    if (weight <= 0.0f) return
    for ((name, overlay) in layer.bones) {
        val current = base[name] ?: SkeletalBonePose()
        val targets = mask?.get(name).orEmpty()
        val rotate = mask == null || SkeletalAnimationTarget.ROTATION in targets
        val translate = mask == null || SkeletalAnimationTarget.TRANSLATION in targets
        val scale = mask == null || SkeletalAnimationTarget.SCALE in targets
        base[name] = when (blend) {
            GeckoLibLayerBlend.REPLACE -> SkeletalBonePose(
                rotation = if (rotate) lerp(current.rotation, overlay.rotation, weight) else current.rotation,
                translation = if (translate) lerp(current.translation, overlay.translation, weight) else current.translation,
                scale = if (scale) lerp(current.scale, overlay.scale, weight) else current.scale,
                preciseRotationDegrees = if (!rotate) current.preciseRotationDegrees else if (weight == 1f && current.rotation == Vec3f.EMPTY) overlay.preciseRotationDegrees else null,
                preciseRotationRadians = if (!rotate) current.preciseRotationRadians else if (weight == 1f && current.rotation == Vec3f.EMPTY) overlay.preciseRotationRadians else null,
            )
            GeckoLibLayerBlend.ADD -> SkeletalBonePose(
                rotation = if (rotate) add(current.rotation, multiply(overlay.rotation, weight)) else current.rotation,
                translation = if (translate) add(current.translation, multiply(overlay.translation, weight)) else current.translation,
                scale = if (scale) multiply(current.scale, lerp(Vec3f(1.0f), overlay.scale, weight)) else current.scale,
                preciseRotationDegrees = if (!rotate) current.preciseRotationDegrees else null,
                preciseRotationRadians = if (!rotate) current.preciseRotationRadians else null,
            )
        }
    }
}

private fun add(left: Vec3f, right: Vec3f) = Vec3f(left.x + right.x, left.y + right.y, left.z + right.z)
private fun multiply(left: Vec3f, right: Vec3f) = Vec3f(left.x * right.x, left.y * right.y, left.z * right.z)
private fun multiply(value: Vec3f, scalar: Float) = Vec3f(value.x * scalar, value.y * scalar, value.z * scalar)
private fun lerp(from: Vec3f, to: Vec3f, delta: Float) = Vec3f(
    from.x + (to.x - from.x) * delta,
    from.y + (to.y - from.y) * delta,
    from.z + (to.z - from.z) * delta,
)
