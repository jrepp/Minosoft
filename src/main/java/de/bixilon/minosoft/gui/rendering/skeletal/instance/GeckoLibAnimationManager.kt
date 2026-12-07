/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerSet
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerSetInspection
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerSetSnapshot
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibHostStateInput
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.time.Duration

data class SkeletalAnimationSnapshot(
    val identity: SkeletalContentIdentity,
    val controllers: GeckoLibControllerSetSnapshot,
)

class GeckoLibAnimationManager(private val instance: SkeletalInstance) {
    private val binding = instance.model.contentIdentity
        ?.takeIf { it.format == SkeletalContentFormat.GECKOLIB }
        ?.let { GeckoLibControllerBindingRegistry.bind(it, instance.model.neutralAnimations) }
    private val renderLayerBinding = instance.model.contentIdentity
        ?.takeIf { it.format == SkeletalContentFormat.GECKOLIB }
        ?.let(GeckoLibRenderLayerRegistry::bind)
    val controllers = binding?.let { GeckoLibControllerSet(instance.model.neutralAnimations, it.definitions, it.boneResetTicks) }
    private val transforms = instance.transform.index()
    private val pendingEvents = mutableListOf<PendingEvent>()
    private var state = GeckoLibAnimationState(0.0f)
    @Volatile
    private var controllerInspection = controllers?.inspect() ?: GeckoLibControllerSetInspection.EMPTY
    var eventConsumer: ((String, SkeletalAnimationEvent) -> Unit)? = null

    val active get() = binding?.active == true && controllers != null
    val trackedDataInputs = run {
        val inputs = linkedMapOf<String, de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibTrackedDataInput>()
        val declared = controllers?.trackedDataInputs.orEmpty() + renderLayerBinding?.definitions.orEmpty().values.flatMap { it.trackedDataInputs }
        for (input in declared) {
            val previous = inputs.putIfAbsent(input.name, input)
            require(previous == null || previous == input) { "Conflicting GeckoLib tracked-data input '${input.name}' between controllers and render layers." }
        }
        require(inputs.size <= 255) { "GeckoLib instance exceeds the 255 tracked-data input limit." }
        require(controllers?.hostStateInputs.orEmpty().none { it.name in inputs }) {
            "GeckoLib tracked-data and host-state input names must be distinct."
        }
        inputs.values.toList()
    }
    val hostStateInputs get() = controllers?.hostStateInputs.orEmpty()
    val inspection get() = if (active) controllerInspection else GeckoLibControllerSetInspection.EMPTY

    fun resolveTrackedData(reader: (Int) -> Any?): Map<String, Double> = trackedDataInputs.associate { input ->
        val value = when (val raw = reader(input.index)) {
            is Boolean -> if (raw) 1.0 else 0.0
            is Number -> raw.toDouble().takeIf(Double::isFinite)
            else -> null
        } ?: input.defaultValue
        input.name to value
    }

    fun resolveHostState(reader: (GeckoLibHostStateInput) -> Double?): Map<String, Double> =
        controllers?.resolveHostState(reader).orEmpty()

    fun triggerEvent(event: ResourceLocation): Int {
        val controllers = controllers ?: return 0
        if (!active) return 0
        return binding?.invoke { controllers.triggerEvent(event) } ?: 0
    }

    init {
        controllers?.eventConsumer = collect@{ animation, event ->
            if (eventConsumer == null) return@collect
            require(pendingEvents.size < MAX_PENDING_EVENTS) {
                "Retained GeckoLib event queue exceeds the $MAX_PENDING_EVENTS event limit."
            }
            pendingEvents += PendingEvent(animation, event)
        }
    }

    fun draw(delta: Duration, state: GeckoLibAnimationState) {
        this.state = state
        val controllers = controllers
        if (!active || controllers == null) {
            pendingEvents.clear()
            return
        }
        val pose = binding?.invoke {
            controllers.update(
                deltaSeconds = delta.inWholeNanoseconds / 1_000_000_000.0f,
                state = state,
            )
        } ?: run {
            pendingEvents.clear()
            return
        }
        controllerInspection = controllers.inspect()
        pose.apply(transforms, SkeletalContentFormat.GECKOLIB)
    }

    fun updateState(state: GeckoLibAnimationState) {
        this.state = state
    }

    fun snapshot(): SkeletalAnimationSnapshot? {
        val identity = instance.model.contentIdentity ?: return null
        val controllers = controllers ?: return null
        if (!active) return null
        return SkeletalAnimationSnapshot(identity, controllers.snapshot())
    }

    fun restore(snapshot: SkeletalAnimationSnapshot): Boolean {
        if (!active || instance.model.contentIdentity != snapshot.identity) return false
        val controllers = controllers ?: return false
        val restored = controllers.restore(snapshot.controllers) > 0
        controllerInspection = controllers.inspect()
        return restored
    }

    fun renderLayer(name: String): GeckoLibRenderLayerDefinition? {
        val binding = renderLayerBinding
        if (binding?.active != true) return null
        return binding.visible(name, state)
    }

    internal fun renderLayer(name: String, registrationId: Long): GeckoLibRenderLayerDefinition? {
        val binding = renderLayerBinding
        if (binding?.active != true || binding.registrationId != registrationId) return null
        return renderLayer(name)
    }

    fun dispatchEvents() {
        if (!active || pendingEvents.isEmpty()) {
            pendingEvents.clear()
            return
        }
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
        controllers?.eventConsumer = null
        controllerInspection = GeckoLibControllerSetInspection.EMPTY
    }

    private data class PendingEvent(
        val animation: String,
        val event: SkeletalAnimationEvent,
    )

    private companion object {
        const val MAX_PENDING_EVENTS = 16_384
    }
}
