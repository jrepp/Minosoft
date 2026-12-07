/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.skeletal

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kutil.time.TimeUtil
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibBlockEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderClock
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.SkeletalAnimationEventPlayback
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.SkeletalAnimationEventTarget
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.SkeletalAnimationEffectRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.SkeletalAnimationEventContext
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.SkeletalAnimationEvents
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRendererInspection
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRendererInspectable
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/**
 * Target-neutral GeckoLib block-entity renderer. A route is resolved while a
 * section cache is built, then this instance retains the selected content
 * generation until the cache is replaced or unloaded.
 */
class GeckoLibBlockEntityRenderer(
    override val entity: BlockEntity,
    private val context: RenderContext,
    val contentModel: BakedSkeletalModel,
    private val geckoClockTicks: () -> Double = GeckoLibRenderClock::ticks,
) : de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderer, BlockEntityRendererInspectable, SkeletalAnimationEventTarget {
    private val skeletal = contentModel.createInstance(context)
    private val effectBinding = contentModel.contentIdentity?.let(SkeletalAnimationEffectRegistry::bind)
    private var light = LightLevel.MAX
    private var lastDraw: ValueTimeMark = TimeUtil.NULL
    @Volatile var drawCalls: Long = 0
        private set
    val localPositionDrawCalls: Long get() = skeletal.geckoLocalPositionDraws
    val localPositionFallbackCalls: Long get() = skeletal.geckoLocalPositionFallbacks
    internal val retainedControllers get() = skeletal.contentAnimation.inspection
    internal val retainedPose get() = skeletal.transform
    override fun inspect() = BlockEntityRendererInspection(
        modelSource = contentModel.contentIdentity?.source?.toString(),
        drawCalls = drawCalls,
        localPositionDrawCalls = localPositionDrawCalls,
        localPositionFallbackCalls = localPositionFallbackCalls,
        controllers = retainedControllers.controllers.map {
            BlockEntityRendererInspection.ControllerInspection(it.name, it.currentClip, it.elapsedSeconds)
        },
        controllerCount = retainedControllers.controllerCount,
        pose = retainedPose,
    )
    override val hasTranslucentPass = contentModel.renderLayers.values.any {
        it.blend != SkeletalRenderLayerBlend.OPAQUE && it.blend != SkeletalRenderLayerBlend.CUTOUT_NO_CULL
    }
    override val castsTranslucentShadow = hasTranslucentPass

    init {
        skeletal.neutralAnimation.eventConsumer = ::dispatch
        skeletal.contentAnimation.eventConsumer = ::dispatch
    }

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun draw() {
        val now = now()
        val delta = if (lastDraw == TimeUtil.NULL) Duration.ZERO else now - lastDraw
        lastDraw = now

        skeletal.transform.reset()
        skeletal.animation.draw(delta)
        val state = SkeletalAnimationState(
            animationClockTicks = geckoClockTicks(),
            ageSeconds = entity.session.world.time.age / 20.0f,
            data = mapOf("query.is_on_ground" to 1.0),
        )
        skeletal.contentAnimation.updateState(state)
        if (skeletal.contentAnimation.active) {
            skeletal.contentAnimation.draw(delta, state)
        } else {
            skeletal.neutralAnimation.draw(delta)
        }
        // Gecko rotates at the bottom-center of the block. Its shared mesh is
        // baked in the standing-entity basis, which block rendering undoes.
        val origin = MVec3f(entity.position - context.camera.offset.offset)
        origin.x += 0.5f; origin.z += 0.5f
        skeletal.update(origin.unsafe, geckoBlockRotation(entity.state))
        skeletal.transform.transform(skeletal.matrix.unsafe)
        if (skeletal.contentAnimation.active) {
            skeletal.contentAnimation.dispatchEvents()
        } else {
            skeletal.neutralAnimation.dispatchEvents()
        }

        val effectiveLight = if (GeckoLibBlockEntityModelRegistry.fullBright(entity.state.block.identifier)) LightLevel.MAX else light
        skeletal.draw(effectiveLight, geckoBlockLighting = true)
        // Entity-texture registrations split those materials out of the base
        // mesh. A block route has no entity texture selector, so draw each
        // layer's declared fallback rather than dropping that geometry.
        val shader = context.skeletal.lightmapShader
        for ((base, layer) in contentModel.entityTextureLayers) {
            val glowActive = contentModel.renderLayers.any { (name, glow) ->
                glow.autoGlowMask && glow.autoGlowSource == base && skeletal.contentAnimation.renderLayer(name, glow.registrationId) != null
            }
            layer.meshes[layer.textureForDraw(base, glowActive)]?.let { mesh ->
                shader.use()
                shader.light = effectiveLight.raw.toInt()
                skeletal.drawMesh(shader, mesh, skeletal.alphaCutoff, geckoBlockLighting = true)
            }
        }
        drawCalls++
        drawRenderLayers(translucent = false)
    }

    override fun drawTranslucent() {
        drawRenderLayers(translucent = true)
    }

    private fun drawRenderLayers(translucent: Boolean) {
        if (skeletal.model.renderLayers.isEmpty()) return
        val system = context.system
        val shader = context.skeletal.lightmapShader
        try {
            for ((name, layer) in skeletal.model.renderLayers) {
                if ((layer.blend != SkeletalRenderLayerBlend.OPAQUE && layer.blend != SkeletalRenderLayerBlend.CUTOUT_NO_CULL) != translucent) continue
                val visibleLayer = skeletal.contentAnimation.renderLayer(name, layer.registrationId) ?: continue
                when (layer.blend) {
                    SkeletalRenderLayerBlend.OPAQUE -> system.reset(
                        faceCulling = false,
                        depth = DepthFunctions.EQUAL,
                    )
                    SkeletalRenderLayerBlend.TRANSLUCENT -> system.reset(
                        blending = true,
                        faceCulling = false,
                        depthMask = false,
                        sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                        destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                        sourceAlpha = BlendingFunctions.ONE,
                        destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                        depth = DepthFunctions.EQUAL,
                    )
                    SkeletalRenderLayerBlend.ADDITIVE -> system.reset(
                        blending = true,
                        faceCulling = false,
                        depthMask = false,
                        sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                        destinationRGB = BlendingFunctions.ONE,
                        sourceAlpha = BlendingFunctions.ONE,
                        destinationAlpha = BlendingFunctions.ONE,
                        depth = DepthFunctions.EQUAL,
                    )
                    SkeletalRenderLayerBlend.CUTOUT_NO_CULL -> system.reset(
                        faceCulling = false,
                        depth = DepthFunctions.LESS_OR_EQUAL,
                    )
                    SkeletalRenderLayerBlend.EYES -> system.reset(
                        blending = true,
                        faceCulling = true,
                        depthMask = false,
                        sourceRGB = BlendingFunctions.ONE,
                        destinationRGB = BlendingFunctions.ONE,
                        sourceAlpha = BlendingFunctions.ONE,
                        destinationAlpha = BlendingFunctions.ONE,
                        depth = DepthFunctions.LESS_OR_EQUAL,
                    )
                }
                shader.use()
                val baseLight = if (GeckoLibBlockEntityModelRegistry.fullBright(entity.state.block.identifier)) LightLevel.MAX else light
                shader.light = (if (layer.fullBright) LightLevel.MAX else baseLight).raw.toInt()
                skeletal.drawMesh(shader, layer.mesh, visibleLayer.alphaCutoff, preserveZeroAlpha = layer.blend == SkeletalRenderLayerBlend.EYES, unshaded = layer.blend == SkeletalRenderLayerBlend.EYES, geckoBlockLighting = true)
            }
        } finally {
            system.reset()
        }
    }

    override fun load() {
        if (skeletal.state == SkeletalModelStates.PREPARING) skeletal.load()
    }

    override fun unload() {
        clearEvents()
        if (skeletal.state == SkeletalModelStates.LOADED) skeletal.unload()
    }

    override fun drop() {
        clearEvents()
        if (skeletal.state == SkeletalModelStates.PREPARING) skeletal.drop()
    }

    private fun clearEvents() {
        skeletal.neutralAnimation.clearEvents()
        skeletal.contentAnimation.clearEvents()
    }

    private fun dispatch(animation: String, event: SkeletalAnimationEvent) {
        val eventContext = SkeletalAnimationEventContext(
            animation = animation,
            event = event,
            position = position(event.locator),
            contentIdentity = contentModel.contentIdentity,
        )
        SkeletalAnimationEvents.dispatch(eventContext)
        SkeletalAnimationEventPlayback.dispatch(eventContext, this, effectBinding)
    }

    override fun playSound(context: SkeletalAnimationEventContext, sound: ResourceLocation) {
        entity.session.world.audio?.play(sound, context.position)
    }

    override fun spawnParticle(context: SkeletalAnimationEventContext, particle: ResourceLocation) {
        val session = entity.session
        val renderer = session.world.particle ?: return
        val type = session.registries.particleType[particle]
            ?: return rejected(context, "Unknown particle type '$particle'.")
        val factory = type.factory
            ?: return rejected(context, "Particle type '$particle' has no native renderer factory.")
        try {
            renderer += factory.build(session, context.position, MVec3d.EMPTY, type.default())
        } catch (error: Throwable) {
            rejected(context, "Could not build particle '$particle': ${error.message}")
        }
    }

    override fun customInstruction(context: SkeletalAnimationEventContext) = Unit

    override fun rejected(context: SkeletalAnimationEventContext, reason: String) {
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) {
            "GECKOLIB_EVENT_REJECTED block=${entity.position} animation=${context.animation} type=${context.event.type} reason=$reason"
        }
    }

    private fun position(locator: String?): Vec3d {
        if (locator.isNullOrBlank()) {
            return Vec3d(entity.position.x + 0.5, entity.position.y + 0.5, entity.position.z + 0.5)
        }
        val transform = skeletal.transform.find(locator)
            ?: return Vec3d(entity.position.x + 0.5, entity.position.y + 0.5, entity.position.z + 0.5)
        val local = transform.matrix.unsafe * transform.pivot
        val offset = context.camera.offset.offset
        return Vec3d(local.x + offset.x, local.y + offset.y, local.z + offset.z)
    }

    private fun TransformInstance.find(name: String): TransformInstance? {
        children[name]?.let { return it }
        for (child in children.values) child.find(name)?.let { return it }
        return null
    }
}

/** GeckoLib's default block-facing transform in the retained mesh basis. */
internal fun geckoBlockRotation(state: BlockState): Vec3f {
    val value = state.properties.entries.firstOrNull { it.key.name == "facing" }?.value
    val direction = when (value) {
        is Directions -> value
        is String -> Directions.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
        else -> null
    } ?: Directions.NORTH
    val pi = Math.PI.toFloat()
    return when (direction) {
        Directions.NORTH -> Vec3f(0f, pi, 0f)
        Directions.SOUTH -> Vec3f(0f, 0f, 0f)
        Directions.WEST -> Vec3f(0f, -pi / 2, 0f)
        Directions.EAST -> Vec3f(0f, pi / 2, 0f)
        Directions.UP -> Vec3f(pi / 2, pi, 0f)
        Directions.DOWN -> Vec3f(-pi / 2, pi, 0f)
    }
}
