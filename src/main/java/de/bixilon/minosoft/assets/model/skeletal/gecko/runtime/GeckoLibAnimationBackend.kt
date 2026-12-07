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
package de.bixilon.minosoft.assets.model.skeletal.gecko.runtime

import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationBackend
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationInspection
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationRuntimeSnapshot
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationSnapshot
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalControllerInspection
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalHostStateInput
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalHostStateQuery
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayer
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalTrackedDataInput
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.time.Duration

private data class GeckoControllerPayload(val snapshot: GeckoLibControllerSetSnapshot) : SkeletalAnimationRuntimeSnapshot

/** Format-owned controller state with no renderer, transform, or window dependency. */
class GeckoLibAnimationBackend(
    private val identity: SkeletalContentIdentity,
    private val animations: Map<String, SkeletalAnimationClip>,
) : SkeletalAnimationBackend {
    private val binding = identity.takeIf { it.format == SkeletalContentFormat.GECKOLIB }
        ?.let { GeckoLibControllerBindingRegistry.bind(it, animations) }
    private val renderLayerBinding = identity.takeIf { it.format == SkeletalContentFormat.GECKOLIB }
        ?.let(GeckoLibRenderLayerRegistry::bind)
    private val controllers = binding?.let { GeckoLibControllerSet(animations, it.definitions, it.boneResetTicks) }
    private val pendingEvents = mutableListOf<PendingEvent>()
    private var state = SkeletalAnimationState(0.0f)
    @Volatile
    private var closed = false
    @Volatile
    private var controllerInspection = controllers?.inspect() ?: GeckoLibControllerSetInspection.EMPTY
    override var eventConsumer: ((String, SkeletalAnimationEvent) -> Unit)? = null

    override val active get() = !closed && binding?.active == true && controllers != null
    private val formatTrackedDataInputs = run {
        val inputs = linkedMapOf<String, GeckoLibTrackedDataInput>()
        val declared = controllers?.trackedDataInputs.orEmpty() + renderLayerBinding?.definitions.orEmpty().values.flatMap { it.trackedDataInputs }
        for (input in declared) {
            val previous = inputs.putIfAbsent(input.name, input)
            require(previous == null || previous == input) { "Conflicting GeckoLib tracked-data input '${input.name}' between controllers and render layers." }
        }
        require(inputs.size <= 255) { "Skeletal instance exceeds the 255 tracked-data input limit." }
        require(controllers?.hostStateInputs.orEmpty().none { it.name in inputs }) {
            "Tracked-data and host-state input names must be distinct."
        }
        inputs.values.toList()
    }
    private val formatHostStateInputs get() = controllers?.hostStateInputs.orEmpty()

    override val trackedDataInputs: List<SkeletalTrackedDataInput> = formatTrackedDataInputs.map {
        SkeletalTrackedDataInput(it.name, it.index, it.defaultValue)
    }
    override val hostStateInputs: List<SkeletalHostStateInput> = formatHostStateInputs.map { input ->
        val query = when (val value = input.query) {
            is GeckoLibHostStateQuery.RandomInteger -> SkeletalHostStateQuery.RandomInteger(value.bound)
            is GeckoLibHostStateQuery.EntityType -> SkeletalHostStateQuery.EntityType(value.identifier)
            is GeckoLibHostStateQuery.NearbyPlayer -> SkeletalHostStateQuery.NearbyPlayer(value.range, value.horizontalExpansion, value.verticalExpansion)
        }
        SkeletalHostStateInput(input.name, query, input.defaultValue)
    }
    override val inspection: SkeletalAnimationInspection
        get() {
            val value = if (active) controllerInspection else GeckoLibControllerSetInspection.EMPTY
            return SkeletalAnimationInspection(value.controllerCount, value.controllers.map {
                SkeletalControllerInspection(
                    it.name, it.currentClip, it.elapsedSeconds, it.remainingSeconds,
                    it.transitionElapsedSeconds, it.transitionDurationSeconds, it.triggered,
                    it.queued, it.queueStageIndex, it.queueStageCount, it.queueCurrentAnimation,
                    it.queueWaitRemainingSeconds, it.completedCycles, it.held, it.rawFinished,
                )
            })
        }

    override fun resolveTrackedData(reader: (Int) -> Any?): Map<String, Double> = formatTrackedDataInputs.associate { input ->
        val value = when (val raw = reader(input.index)) {
            is Boolean -> if (raw) 1.0 else 0.0
            is Number -> raw.toDouble().takeIf(Double::isFinite)
            else -> null
        } ?: input.defaultValue
        input.name to value
    }

    override fun resolveHostState(reader: (SkeletalHostStateInput) -> Double?): Map<String, Double> =
        controllers?.resolveHostState { input -> reader(hostStateInputs.first { it.name == input.name }) }.orEmpty()

    override fun triggerEvent(event: ResourceLocation): Int {
        val controllers = controllers ?: return 0
        if (!active) return 0
        return binding?.invoke { controllers.triggerEvent(event) } ?: 0
    }

    init {
        controllers?.eventConsumer = collect@{ animation, event ->
            if (eventConsumer == null) return@collect
            require(pendingEvents.size < MAX_PENDING_EVENTS) {
                "Retained animation event queue exceeds the $MAX_PENDING_EVENTS event limit."
            }
            pendingEvents += PendingEvent(animation, event)
        }
    }

    override fun update(delta: Duration, state: SkeletalAnimationState): de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose? {
        this.state = state
        val controllers = controllers
        if (!active || controllers == null) {
            pendingEvents.clear()
            return null
        }
        val pose = binding?.invoke {
            controllers.update(
                deltaSeconds = delta.inWholeNanoseconds / 1_000_000_000.0f,
                state = state.toFormatState(),
            )
        } ?: run {
            pendingEvents.clear()
            return null
        }
        controllerInspection = controllers.inspect()
        return pose
    }

    override fun updateState(state: SkeletalAnimationState) { this.state = state }

    override fun snapshot(): SkeletalAnimationSnapshot? {
        val controllers = controllers ?: return null
        if (!active) return null
        return SkeletalAnimationSnapshot(identity, GeckoControllerPayload(controllers.snapshot()))
    }

    override fun restore(snapshot: SkeletalAnimationSnapshot): Boolean {
        if (!active || identity != snapshot.identity) return false
        val payload = snapshot.state as? GeckoControllerPayload ?: return false
        val controllers = controllers ?: return false
        val restored = controllers.restore(payload.snapshot) > 0
        controllerInspection = controllers.inspect()
        return restored
    }

    override fun renderLayer(name: String, registrationId: Long?): SkeletalRenderLayer? {
        val binding = renderLayerBinding
        if (!active || binding?.active != true || registrationId != null && binding.registrationId != registrationId) return null
        val definition = binding.visible(name, state.toFormatState()) ?: return null
        return SkeletalRenderLayer(
            definition.name,
            definition.texture,
            when (definition.blend) {
                GeckoLibRenderLayerBlend.OPAQUE -> SkeletalRenderLayerBlend.OPAQUE
                GeckoLibRenderLayerBlend.TRANSLUCENT -> SkeletalRenderLayerBlend.TRANSLUCENT
                GeckoLibRenderLayerBlend.ADDITIVE -> SkeletalRenderLayerBlend.ADDITIVE
                GeckoLibRenderLayerBlend.CUTOUT_NO_CULL -> SkeletalRenderLayerBlend.CUTOUT_NO_CULL
                GeckoLibRenderLayerBlend.EYES -> SkeletalRenderLayerBlend.EYES
            },
            definition.fullBright,
            definition.alphaCutoff,
            definition.autoGlowMask,
            binding.registrationId,
        )
    }

    override fun dispatchEvents() {
        if (!active || pendingEvents.isEmpty()) {
            pendingEvents.clear()
            return
        }
        val consumer = eventConsumer
        try {
            if (consumer != null) for ((animation, event) in pendingEvents) consumer(animation, event)
        } finally {
            pendingEvents.clear()
        }
    }

    override fun clearEvents() {
        pendingEvents.clear()
        eventConsumer = null
        controllers?.eventConsumer = null
        controllerInspection = GeckoLibControllerSetInspection.EMPTY
    }

    override fun close() {
        if (closed) return
        closed = true
        clearEvents()
    }

    private fun SkeletalAnimationState.toFormatState() = GeckoLibAnimationState(ageSeconds, moving, data, animationClockTicks)
    private data class PendingEvent(val animation: String, val event: SkeletalAnimationEvent)

    private companion object { const val MAX_PENDING_EVENTS = 16_384 }
}
