/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.skeletal.gecko.runtime

import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalEntityRoutes
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.SkeletalModelTarget
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.util.concurrent.atomic.AtomicLong

data class GeckoLibControllerBindingContext(
    val identity: SkeletalContentIdentity,
    val animations: Map<String, SkeletalAnimationClip>,
)

fun interface GeckoLibControllerBindingFactory {
    fun create(context: GeckoLibControllerBindingContext): List<GeckoLibControllerDefinition>
}

fun interface GeckoLibRenderLayerPredicate {
    fun visible(state: GeckoLibAnimationState): Boolean
}

enum class GeckoLibRenderLayerBlend {
    OPAQUE,
    TRANSLUCENT,
    ADDITIVE,
    CUTOUT_NO_CULL,
    EYES;

    fun toNeutral() = when (this) {
        OPAQUE -> SkeletalRenderLayerBlend.OPAQUE
        TRANSLUCENT -> SkeletalRenderLayerBlend.TRANSLUCENT
        ADDITIVE -> SkeletalRenderLayerBlend.ADDITIVE
        CUTOUT_NO_CULL -> SkeletalRenderLayerBlend.CUTOUT_NO_CULL
        EYES -> SkeletalRenderLayerBlend.EYES
    }

    companion object {
        fun fromNeutral(blend: SkeletalRenderLayerBlend) = when (blend) {
            SkeletalRenderLayerBlend.OPAQUE -> OPAQUE
            SkeletalRenderLayerBlend.TRANSLUCENT -> TRANSLUCENT
            SkeletalRenderLayerBlend.ADDITIVE -> ADDITIVE
            SkeletalRenderLayerBlend.CUTOUT_NO_CULL -> CUTOUT_NO_CULL
            SkeletalRenderLayerBlend.EYES -> EYES
        }
    }
}

data class GeckoLibRenderLayerDefinition(
    val name: String,
    val texture: ResourceLocation,
    val blend: GeckoLibRenderLayerBlend = GeckoLibRenderLayerBlend.TRANSLUCENT,
    val fullBright: Boolean = false,
    val alphaCutoff: Float = 0f,
    val predicate: GeckoLibRenderLayerPredicate = GeckoLibRenderLayerPredicate { true },
    /** When set, derive this layer and its base from GeckoLib's companion glow mask. */
    val autoGlowMask: Boolean = false,
    val trackedDataInputs: List<GeckoLibTrackedDataInput> = emptyList(),
) {
    init {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) {
            "GeckoLib render-layer name must contain 1..$MAX_NAME_LENGTH characters."
        }
        require(alphaCutoff.isFinite() && alphaCutoff in 0f..1f) { "Invalid GeckoLib render-layer alpha cutoff" }
        require(trackedDataInputs.size <= 255 && trackedDataInputs.map { it.name }.distinct().size == trackedDataInputs.size) {
            "GeckoLib render-layer tracked-data inputs must have at most 255 distinct names."
        }
        require(!autoGlowMask || blend == GeckoLibRenderLayerBlend.TRANSLUCENT && fullBright && texture.path.endsWith(".png")) {
            "Automatic glow masks require a PNG base texture and a full-bright translucent layer."
        }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 256
    }
}

/**
 * Connects an adapted mod's source-native controller definitions to a stable
 * Gecko geometry identity. Closing a registration immediately disables its
 * callbacks for existing instances and prevents new bindings.
 */
object GeckoLibControllerBindingRegistry {
    internal class Binding internal constructor(
        private val registration: QuiescentCallback<GeckoLibControllerBindingFactory>,
        val definitions: List<GeckoLibControllerDefinition>,
        val boneResetTicks: Double,
    ) {
        val active get() = registration.isActive

        fun <R> invoke(action: () -> R): R? = registration.invoke { action() }
    }

    private class Registration(
        val id: Long,
        val owner: String,
        val identity: SkeletalContentIdentity,
        val factory: QuiescentCallback<GeckoLibControllerBindingFactory>,
        val boneResetTicks: Double,
    )

    private val nextId = AtomicLong()
    private val registrations = linkedMapOf<SkeletalContentIdentity, Registration>()

    fun register(
        owner: String,
        identity: SkeletalContentIdentity,
        factory: GeckoLibControllerBindingFactory,
    ): AutoCloseable = register(owner, identity, 1.0, factory)

    /** The reset duration belongs to the animatable, shared by its controllers. */
    @Synchronized
    fun register(
        owner: String,
        identity: SkeletalContentIdentity,
        boneResetTicks: Double,
        factory: GeckoLibControllerBindingFactory,
    ): AutoCloseable {
        require(boneResetTicks.isFinite() && boneResetTicks > 0.0) {
            "GeckoLib bone reset duration must be finite and positive."
        }
        require(owner.isNotBlank() && owner.length <= MAX_OWNER_LENGTH) {
            "GeckoLib controller-binding owner must contain 1..$MAX_OWNER_LENGTH characters."
        }
        require(identity.format == SkeletalContentFormat.GECKOLIB) {
            "GeckoLib controller bindings require a GeckoLib content identity."
        }
        require(registrations.size < MAX_REGISTRATIONS) {
            "GeckoLib controller bindings exceed the $MAX_REGISTRATIONS registration limit."
        }
        require(identity !in registrations) {
            "GeckoLib controller binding for $identity is already registered."
        }

        val registration = Registration(nextId.incrementAndGet(), owner, identity, QuiescentCallback(factory), boneResetTicks)
        registrations[identity] = registration
        return AutoCloseable {
            val removed = synchronized(this) { registrations.remove(identity, registration) }
            if (removed) registration.factory.close()
        }
    }

    internal fun bind(
        identity: SkeletalContentIdentity,
        animations: Map<String, SkeletalAnimationClip>,
    ): Binding? {
        val registration = synchronized(this) { registrations[identity] } ?: return null
        val definitions = registration.factory.invoke {
            it.create(GeckoLibControllerBindingContext(identity, animations.toMap()))
        } ?: return null
        require(definitions.isNotEmpty()) {
            "GeckoLib controller binding for $identity did not create any controllers."
        }
        return Binding(registration.factory, definitions.toList(), registration.boneResetTicks)
    }

    /**
     * Creates a headless manager for a generic object animatable. The returned
     * manager remains bound to this exact registration's quiescent lifecycle.
     */
    fun createManager(
        identity: SkeletalContentIdentity,
        animations: Map<String, SkeletalAnimationClip>,
    ): GeckoLibAnimatableManager? {
        val binding = bind(identity, animations) ?: return null
        return GeckoLibAnimatableManager(
            GeckoLibControllerSet(animations, binding.definitions, binding.boneResetTicks),
            binding,
        )
    }

    @Synchronized
    fun owners(): Map<SkeletalContentIdentity, String> = registrations.mapValues { it.value.owner }

    private const val MAX_OWNER_LENGTH = 256
    private const val MAX_REGISTRATIONS = 4_096
}

enum class GeckoLibModelTarget {
    ENTITY,
    BLOCK_ENTITY,
    ITEM,
    ARMOR,
}

private fun SkeletalModelTarget.toGeckoTarget() = when (this) {
    SkeletalModelTarget.ENTITY -> GeckoLibModelTarget.ENTITY
    SkeletalModelTarget.BLOCK_ENTITY -> GeckoLibModelTarget.BLOCK_ENTITY
    SkeletalModelTarget.ITEM -> GeckoLibModelTarget.ITEM
    SkeletalModelTarget.ARMOR -> GeckoLibModelTarget.ARMOR
}

data class GeckoLibModelRoute(
    val target: GeckoLibModelTarget,
    val identifier: ResourceLocation,
)

/**
 * Routes a source-game render target to one adapted GeckoLib geometry
 * identity. The lookup remains dynamic: registrations never retain a content
 * generation, and renderer instances acquire their own generation lease from
 * the resolved baked model.
 */
object GeckoLibModelRouteRegistry {
    private data class Registration(
        val owner: String,
        val identity: SkeletalContentIdentity,
        val fullBright: Boolean,
    )

    private val registrations = linkedMapOf<GeckoLibModelRoute, Registration>()

    fun register(
        owner: String,
        target: SkeletalModelTarget,
        identifier: ResourceLocation,
        identity: SkeletalContentIdentity,
        fullBright: Boolean = false,
    ): AutoCloseable = register(owner, target.toGeckoTarget(), identifier, identity, fullBright)

    @Synchronized
    fun register(
        owner: String,
        target: GeckoLibModelTarget,
        identifier: ResourceLocation,
        identity: SkeletalContentIdentity,
        fullBright: Boolean = false,
    ): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= MAX_OWNER_LENGTH) {
            "GeckoLib model-route owner must contain 1..$MAX_OWNER_LENGTH characters."
        }
        require(identity.format == SkeletalContentFormat.GECKOLIB) {
            "GeckoLib model routes require a GeckoLib content identity."
        }
        require(!fullBright || target == GeckoLibModelTarget.BLOCK_ENTITY) { "Full brightness is only defined for block-entity routes." }
        require(registrations.size < MAX_REGISTRATIONS) {
            "GeckoLib model routes exceed the $MAX_REGISTRATIONS registration limit."
        }
        val route = GeckoLibModelRoute(target, identifier)
        require(route !in registrations) {
            "GeckoLib $target model route for $identifier is already registered."
        }
        val entityRoute = if (target == GeckoLibModelTarget.ENTITY) SkeletalEntityRoutes.register(identifier, identity) else null
        val registration = Registration(owner, identity, fullBright)
        registrations[route] = registration
        return AutoCloseable {
            synchronized(this) {
                if (registrations.remove(route, registration)) entityRoute?.close()
            }
        }
    }

    @Synchronized
    fun identity(target: SkeletalModelTarget, identifier: ResourceLocation): SkeletalContentIdentity? = identity(target.toGeckoTarget(), identifier)

    @Synchronized
    fun identity(target: GeckoLibModelTarget, identifier: ResourceLocation): SkeletalContentIdentity? =
        registrations[GeckoLibModelRoute(target, identifier)]?.identity

    fun fullBright(target: SkeletalModelTarget, identifier: ResourceLocation): Boolean = fullBright(target.toGeckoTarget(), identifier)

    @Synchronized
    fun fullBright(target: GeckoLibModelTarget, identifier: ResourceLocation): Boolean =
        registrations[GeckoLibModelRoute(target, identifier)]?.fullBright ?: false

    @Synchronized
    fun owners(): Map<GeckoLibModelRoute, String> = registrations.mapValues { it.value.owner }

    private const val MAX_OWNER_LENGTH = 256
    private const val MAX_REGISTRATIONS = 4_096
}

object GeckoLibEntityModelRegistry {
    fun register(owner: String, entity: ResourceLocation, identity: SkeletalContentIdentity) =
        GeckoLibModelRouteRegistry.register(owner, GeckoLibModelTarget.ENTITY, entity, identity)

    fun identity(entity: ResourceLocation) =
        GeckoLibModelRouteRegistry.identity(GeckoLibModelTarget.ENTITY, entity)

    fun owners(): Map<ResourceLocation, String> = GeckoLibModelRouteRegistry.owners()
        .filterKeys { it.target == GeckoLibModelTarget.ENTITY }
        .mapKeys { it.key.identifier }
}

object GeckoLibBlockEntityModelRegistry {
    fun register(owner: String, block: ResourceLocation, identity: SkeletalContentIdentity, fullBright: Boolean = false) =
        GeckoLibModelRouteRegistry.register(owner, GeckoLibModelTarget.BLOCK_ENTITY, block, identity, fullBright)

    fun identity(block: ResourceLocation) =
        GeckoLibModelRouteRegistry.identity(GeckoLibModelTarget.BLOCK_ENTITY, block)

    fun fullBright(block: ResourceLocation) = GeckoLibModelRouteRegistry.fullBright(GeckoLibModelTarget.BLOCK_ENTITY, block)

    fun owners(): Map<ResourceLocation, String> = GeckoLibModelRouteRegistry.owners()
        .filterKeys { it.target == GeckoLibModelTarget.BLOCK_ENTITY }
        .mapKeys { it.key.identifier }
}

object GeckoLibItemModelRegistry {
    fun register(owner: String, item: ResourceLocation, identity: SkeletalContentIdentity) =
        GeckoLibModelRouteRegistry.register(owner, GeckoLibModelTarget.ITEM, item, identity)

    fun identity(item: ResourceLocation) =
        GeckoLibModelRouteRegistry.identity(GeckoLibModelTarget.ITEM, item)

    fun owners(): Map<ResourceLocation, String> = GeckoLibModelRouteRegistry.owners()
        .filterKeys { it.target == GeckoLibModelTarget.ITEM }
        .mapKeys { it.key.identifier }
}

object GeckoLibArmorModelRegistry {
    fun register(owner: String, item: ResourceLocation, identity: SkeletalContentIdentity) =
        GeckoLibModelRouteRegistry.register(owner, GeckoLibModelTarget.ARMOR, item, identity)

    fun identity(item: ResourceLocation) =
        GeckoLibModelRouteRegistry.identity(GeckoLibModelTarget.ARMOR, item)

    fun owners(): Map<ResourceLocation, String> = GeckoLibModelRouteRegistry.owners()
        .filterKeys { it.target == GeckoLibModelTarget.ARMOR }
        .mapKeys { it.key.identifier }
}

/**
 * Declares extra full-model texture passes for one Gecko geometry identity.
 * Meshes are generation-owned; closing the registration immediately prevents
 * retained instances from invoking predicates or drawing its passes.
 */
object GeckoLibRenderLayerRegistry {
    internal class Binding internal constructor(
        val registrationId: Long,
        private val registration: QuiescentCallback<Map<String, GeckoLibRenderLayerDefinition>>,
        val definitions: Map<String, GeckoLibRenderLayerDefinition>,
    ) {
        val active get() = registration.isActive

        fun visible(name: String, state: GeckoLibAnimationState): GeckoLibRenderLayerDefinition? =
            registration.invoke { definitions ->
                definitions[name]?.takeIf { it.predicate.visible(state) }
            }
    }

    private class Registration(
        val id: Long,
        val owner: String,
        val definitions: QuiescentCallback<Map<String, GeckoLibRenderLayerDefinition>>,
    )

    internal data class Snapshot(
        val registrationId: Long,
        val definitions: List<GeckoLibRenderLayerDefinition>,
    )

    private val nextId = AtomicLong()
    private val registrations = linkedMapOf<SkeletalContentIdentity, Registration>()

    @Synchronized
    fun register(
        owner: String,
        identity: SkeletalContentIdentity,
        definitions: List<GeckoLibRenderLayerDefinition>,
    ): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= MAX_OWNER_LENGTH) {
            "GeckoLib render-layer owner must contain 1..$MAX_OWNER_LENGTH characters."
        }
        require(identity.format == SkeletalContentFormat.GECKOLIB) {
            "GeckoLib render layers require a GeckoLib content identity."
        }
        require(definitions.isNotEmpty() && definitions.size <= MAX_LAYERS) {
            "GeckoLib render-layer registration must contain 1..$MAX_LAYERS layers."
        }
        require(definitions.map { it.name }.distinct().size == definitions.size) {
            "GeckoLib render-layer names must be unique for $identity."
        }
        val inputs = linkedMapOf<String, GeckoLibTrackedDataInput>()
        definitions.flatMap { it.trackedDataInputs }.forEach { input ->
            val previous = inputs.putIfAbsent(input.name, input)
            require(previous == null || previous == input) { "Conflicting GeckoLib render-layer tracked-data input '${input.name}'." }
        }
        require(inputs.size <= 255) { "GeckoLib render layers exceed the 255 tracked-data input limit." }
        require(registrations.size < MAX_REGISTRATIONS) {
            "GeckoLib render layers exceed the $MAX_REGISTRATIONS registration limit."
        }
        require(identity !in registrations) {
            "GeckoLib render layers for $identity are already registered."
        }
        val registration = Registration(
            nextId.incrementAndGet(),
            owner,
            QuiescentCallback(definitions.associateBy { it.name }),
        )
        registrations[identity] = registration
        return AutoCloseable {
            val removed = synchronized(this) { registrations.remove(identity, registration) }
            if (removed) registration.definitions.close()
        }
    }

    internal fun bind(identity: SkeletalContentIdentity): Binding? {
        val registration = synchronized(this) { registrations[identity] } ?: return null
        if (!registration.definitions.isActive) return null
        return Binding(registration.id, registration.definitions, registration.definitions.value)
    }

    internal fun snapshot(identity: SkeletalContentIdentity): Snapshot? {
        val registration = synchronized(this) { registrations[identity] } ?: return null
        return registration.definitions.invoke {
            Snapshot(registration.id, it.values.toList())
        }
    }

    @Synchronized
    fun owners(): Map<SkeletalContentIdentity, String> = registrations.mapValues { it.value.owner }

    private const val MAX_OWNER_LENGTH = 256
    private const val MAX_LAYERS = 256
    private const val MAX_REGISTRATIONS = 4_096
}
