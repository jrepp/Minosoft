/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.entities.feature.skeletal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import de.bixilon.minosoft.gui.rendering.entities.easteregg.EntityEasterEggs.isFlipped
import de.bixilon.minosoft.gui.rendering.entities.feature.DrawableEntityRenderFeature
import de.bixilon.minosoft.gui.rendering.entities.feature.EntityRenderStateKeys
import de.bixilon.minosoft.gui.rendering.entities.outline.EntityOutlineFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.EntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.LivingEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityLayer
import de.bixilon.minosoft.gui.rendering.shader.SceneProgramFamily
import de.bixilon.minosoft.gui.rendering.shader.pipeline.IrisEntityOverlay
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureMaterialFrame
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.Colors
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions
import kotlin.time.Duration
import kotlin.random.Random

open class SkeletalFeature(
    renderer: EntityRenderer<*>,
    val instance: SkeletalInstance,
) : DrawableEntityRenderFeature(renderer, EntityRenderStateKeys.SKELETAL), EntityOutlineFeature {
    override val castsShadow get() = true
    override val additionalLayers: Set<EntityLayer>
        get() = if (layer == EntityLayer.Translucent) emptySet() else TRANSLUCENT_LAYER
    protected val manager = renderer.renderer.context.skeletal
    private val rotation = MVec3f()
    private val expressionRandom = Random(renderer.entity.uuid?.hashCode() ?: renderer.entity.id ?: 0)
    private val hostRandom = Random((renderer.entity.uuid?.hashCode() ?: renderer.entity.id ?: 0) xor HOST_RANDOM_SALT)
    private val expressionContext = CemEntityExpressionContextFactory(renderer)
    private var entityTexture: EntityTextureMaterialFrame? = null
    private var entityTextures: Map<de.bixilon.minosoft.data.registries.identified.ResourceLocation, EntityTextureMaterialFrame> = emptyMap()
    private val animationEvents = SkeletalEntityEventConsumer(renderer, instance)
    private var animationEventCursor = 0L
    private val publishesCemRenderEffects =
        instance.model.contentIdentity?.format == SkeletalContentFormat.OPTIFINE_CEM
    private val sourceSpaceLighting = instance.model.contentIdentity?.format?.usesSourceSpaceConvention == true
    /**
     * Acceptance-only material override for proving the retained emissive
     * entity layer when the current scene has no authored emissive companion.
     * Normal rendering leaves this false and remains entirely asset-driven.
     */
    @Volatile
    var referenceEmissiveBaseOverride = false

    protected var position = Vec3d.EMPTY
    protected var yaw = 0.0f

    constructor(renderer: EntityRenderer<*>, model: BakedSkeletalModel) : this(renderer, model.createInstance(renderer.renderer.context))

    init {
        instance.neutralAnimation.eventConsumer = animationEvents::dispatch
        instance.contentAnimation.eventConsumer = animationEvents::dispatch
    }

    // TODO. free instance when out of view distance?


    protected open fun updatePosition() {
        val renderInfo = renderer.info
        val yaw = renderInfo.bodyYaw
        val position = renderInfo.position

        var changes = 0
        if (this.position != position) {
            changes++
            this.position = position
        }
        if (this.yaw != yaw) {
            changes++
            this.yaw = yaw
        }
        if (changes == 0) return
        if (renderer.entity.isFlipped()) {
            this.yaw *= -1.0f
        }
        updateInstance()
    }

    protected open fun updateInstance() {
        this.rotation.y = if (sourceSpaceLighting && renderer.entity !is de.bixilon.minosoft.data.entities.entities.LivingEntity) 0f else -yaw.rad
        instance.update(this.rotation.unsafe, renderer.matrix.unsafe)
    }

    // Local joints must be posed before the hierarchy bakes render matrices.
    protected open fun poseJoints(delta: Duration) = Unit

    override fun update(delta: Duration) {
        super.update(delta)
        instance.transform.reset()
        updatePosition()
        instance.animation.draw(delta)
        replayEntityAnimations()
        val animationState = if (instance.model.contentIdentity?.format?.usesSourceSpaceConvention == true) {
            val entity = renderer.entity
            val velocity = entity.physics.velocity
            SkeletalAnimationState(
                ageSeconds = SkeletalAnimationState.entityLifetimeSeconds(entity.age, entity.renderInfo.partialTick),
                animationClockTicks = SkeletalAnimationState.entityAnimationClockTicks(entity.age, entity.renderInfo.partialTick),
                moving = velocity.x * velocity.x + velocity.z * velocity.z > MOVEMENT_EPSILON_SQUARED,
                data = buildMap {
                    put("query.is_on_ground", if (entity.physics.onGround) 1.0 else 0.0)
                    put("query.is_in_water", if (entity.physics.inWater) 1.0 else 0.0)
                    put("query.is_sneaking", if (entity.isSneaking) 1.0 else 0.0)
                    put("query.is_sprinting", if (entity.isSprinting) 1.0 else 0.0)
                    put("query.is_swimming", if (entity.isSwimming) 1.0 else 0.0)
                    putAll(instance.contentAnimation.resolveTrackedData(entity.data::raw))
                    putAll(instance.contentAnimation.resolveHostState { input ->
                        SkeletalEntityHostStateResolver.resolve(entity, input, hostRandom)
                    })
                },
            )
        } else {
            null
        }
        if (animationState != null) instance.contentAnimation.updateState(animationState)
        if (instance.contentAnimation.active) {
            instance.contentAnimation.draw(delta, requireNotNull(animationState))
        } else {
            instance.neutralAnimation.draw(delta)
        }
        entityTextures = renderer.renderer.context.models.skeletal.entityTextures(renderer.entity, instance.model)
        entityTexture = if (instance.model.entityTextureLayers.isEmpty()) entityTextures.values.singleOrNull() else null
        expressionContext.ruleIndex = entityTexture?.ruleIndex
            ?: entityTextures.values.firstOrNull()?.ruleIndex
            ?: 0
        if (instance.cemExpression.active) {
            instance.cemExpression.context = expressionContext.create(expressionRandom::nextDouble)
            instance.cemExpression.draw()
            if (publishesCemRenderEffects) {
                renderer.renderEffects.publish(this, instance.cemExpression.render)
            }
        }
        poseJoints(delta)
        instance.transform.transform(instance.matrix.unsafe)
        if (instance.contentAnimation.active) {
            instance.contentAnimation.dispatchEvents()
        } else {
            instance.neutralAnimation.dispatchEvents()
        }
        instance.material = entityTexture?.base
    }

    private fun replayEntityAnimations() {
        if (!instance.contentAnimation.active) return
        val entity = renderer.entity
        val batch = entity.animationEvents.readAfter(animationEventCursor)
        animationEventCursor = batch.latestSequence
        for (event in batch.events) {
            val age = entity.age - event.entityAge
            if (age !in 0..MAX_REPLAY_AGE_TICKS) continue
            instance.contentAnimation.triggerEvent(de.bixilon.minosoft.data.registries.identified.ResourceLocation("minecraft", "entity_animation/${event.animation.name.lowercase()}"))
        }
    }

    override fun prepare() {
        super<DrawableEntityRenderFeature>.prepare()
        if (instance.state == SkeletalModelStates.PREPARING) {
            instance.load()
        }
    }

    override fun draw() {
        manager.shader.entityColor = entityColor()
        val tint = tint()
        instance.draw(tint, sourceSpaceLighting)
        if (instance.model.entityTextureLayers.isNotEmpty()) {
            val shader = manager.shader
            for ((base, layer) in instance.model.entityTextureLayers) {
                val texture = selectedTexture(base, layer)
                layer.meshes[texture]?.let { instance.drawMesh(shader, it, instance.alphaCutoff, false, false, false, sourceSpaceLighting) }
            }
        }
        drawContentRenderLayers(tint, translucent = false)
    }

    override fun drawLayer(layer: EntityLayer) {
        if (layer == this.layer) return draw()
        if (layer != EntityLayer.Translucent) return
        manager.shader.entityColor = entityColor()
        val tint = tint()
        drawContentRenderLayers(tint, translucent = true)
        drawEmissive()
    }

    private fun tint(): de.bixilon.minosoft.data.text.formatting.color.RGBColor {
        return modelTint(renderer.light.value)
    }

    private fun entityColor() = (renderer as? LivingEntityRenderer<*>)
        ?.let { IrisEntityOverlay.resolve(it.entity) }
        ?: de.bixilon.kmath.vec.vec4.f.Vec4f.EMPTY

    private fun drawEmissive() {
        val emissiveMeshes = if (referenceEmissiveBaseOverride) {
            referenceEmissiveBaseMeshes()
        } else if (instance.model.entityTextureLayers.isEmpty()) {
            entityTexture?.emissive?.let { emissive ->
                listOf(instance.model.mesh(emissive))
            }.orEmpty()
        } else {
            instance.model.entityTextureLayers.mapNotNull { (base, layer) ->
                entityTextures[base]?.emissive?.let(layer.meshes::get)
            }
        }
        if (emissiveMeshes.isEmpty()) return
        val system = renderer.renderer.context.system
        try {
            system.reset(
                blending = true,
                faceCulling = false,
                depthMask = false,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                destinationRGB = BlendingFunctions.ONE,
                sourceAlpha = BlendingFunctions.ONE,
                destinationAlpha = BlendingFunctions.ONE,
                depth = DepthFunctions.EQUAL,
            )
            val shader = manager.shader
            shader.withProgramFamily(SceneProgramFamily.ENTITY_EYES) {
                shader.tint = ChatColors.WHITE.rgb()
                emissiveMeshes.forEach { instance.drawMesh(shader, it, 0f, false, false, false, sourceSpaceLighting) }
            }
        } finally {
            system.reset()
        }
    }

    val referenceEmissiveBaseMeshCount: Int
        get() = referenceEmissiveBaseMeshes().size

    private fun referenceEmissiveBaseMeshes() = if (instance.model.entityTextureLayers.isEmpty()) {
        listOf(instance.model.mesh(entityTexture?.base ?: instance.material ?: instance.model.entityTextureBase))
    } else {
        instance.model.entityTextureLayers.mapNotNull { (base, layer) ->
            layer.meshes[selectedTexture(base, layer)]
        }
    }

    /**
     * Allows stateful render layers such as dyed sheep wool to preserve the
     * entity light/damage tint while adding their own material color.
     */
    protected open fun modelTint(tint: de.bixilon.minosoft.data.text.formatting.color.RGBColor) = tint

    override fun drawOutline(color: RGBAColor) {
        val system = renderer.renderer.context.system
        val shader = manager.shader
        try {
            system.reset(depthTest = false, blending = false, faceCulling = false, depthMask = false)
            shader.outlineColor = color
            instance.drawMesh(shader, instance.model.mesh(instance.material), instance.alphaCutoff, false, false, false, sourceSpaceLighting)
            if (instance.model.entityTextureLayers.isNotEmpty()) {
                for ((base, layer) in instance.model.entityTextureLayers) {
                    val texture = selectedTexture(base, layer)
                    layer.meshes[texture]?.let { instance.drawMesh(shader, it, instance.alphaCutoff, false, false, false, sourceSpaceLighting) }
                }
            }
            for ((name, layer) in instance.model.renderLayers) {
                if (layer.autoGlowMask && entityTextures.values.none { it.base == layer.autoGlowSource }) continue
                val visibleLayer = instance.contentAnimation.renderLayer(name, layer.registrationId) ?: continue
                instance.drawMesh(shader, layer.mesh, visibleLayer.alphaCutoff, false, false, false, sourceSpaceLighting)
            }
            if (instance.model.entityTextureLayers.isEmpty()) {
                entityTexture?.emissive?.let { instance.drawMesh(shader, instance.model.mesh(it), 0f, false, false, false, sourceSpaceLighting) }
            } else {
                for ((base, layer) in instance.model.entityTextureLayers) {
                    entityTextures[base]?.emissive?.let(layer.meshes::get)?.let { instance.drawMesh(shader, it, 0f, false, false, false, sourceSpaceLighting) }
                }
            }
        } finally {
            shader.outlineColor = Colors.TRANSPARENT
            system.reset(depthTest = false, blending = false, faceCulling = false, depthMask = false)
        }
    }

    private fun selectedTexture(
        base: de.bixilon.minosoft.data.registries.identified.ResourceLocation,
        layer: de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedEntityTextureLayer,
    ): de.bixilon.minosoft.data.registries.identified.ResourceLocation {
        val selected = entityTextures[base]?.base ?: base
        val active = instance.model.renderLayers.any { (name, glow) ->
            glow.autoGlowMask && glow.autoGlowSource == selected && instance.contentAnimation.renderLayer(name, glow.registrationId) != null
        }
        return layer.textureForDraw(selected, active)
    }

    private fun drawContentRenderLayers(
        tint: de.bixilon.minosoft.data.text.formatting.color.RGBColor,
        translucent: Boolean,
    ) {
        if (instance.model.renderLayers.isEmpty()) return
        val system = renderer.renderer.context.system
        val shader = manager.shader
        try {
            for ((name, layer) in instance.model.renderLayers) {
                val translucentLayer = layer.blend != SkeletalRenderLayerBlend.OPAQUE && layer.blend != SkeletalRenderLayerBlend.CUTOUT_NO_CULL
                if (translucentLayer != translucent) continue
                if (layer.autoGlowMask && entityTextures.values.none { it.base == layer.autoGlowSource }) continue
                val visibleLayer = instance.contentAnimation.renderLayer(name, layer.registrationId) ?: continue
                when (layer.blend) {
                    SkeletalRenderLayerBlend.OPAQUE -> system.reset(
                        faceCulling = false,
                        depth = DepthFunctions.EQUAL,
                    )
                    SkeletalRenderLayerBlend.TRANSLUCENT -> if (layer.autoGlowMask) GeckoAutoGlowRenderState.apply(system) else system.reset(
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
                val drawLayer = {
                    shader.tint = if (layer.fullBright) ChatColors.WHITE.rgb() else tint
                    instance.drawMesh(shader, layer.mesh, visibleLayer.alphaCutoff, layer.blend == SkeletalRenderLayerBlend.EYES, layer.blend == SkeletalRenderLayerBlend.EYES, layer.blend == SkeletalRenderLayerBlend.EYES, sourceSpaceLighting)
                }
                if (!layer.fullBright || layer.blend != SkeletalRenderLayerBlend.ADDITIVE && layer.blend != SkeletalRenderLayerBlend.EYES && !layer.autoGlowMask) {
                    shader.use()
                    drawLayer()
                } else {
                    shader.withProgramFamily(SceneProgramFamily.ENTITY_EYES, drawLayer)
                }
            }
        } finally {
            system.reset()
        }
    }


    override fun unload() {
        super.unload()
        if (publishesCemRenderEffects) renderer.renderEffects.clear(this)
        instance.neutralAnimation.clearEvents()
        instance.contentAnimation.clearEvents()
        if (instance.state == SkeletalModelStates.PREPARING) {
            instance.drop()
        } else {
            instance.unload()
        }
    }

    override fun invalidate() {
        super.invalidate()
        this.position = Vec3d.EMPTY
        this.yaw = 0.0f
    }

    private companion object {
        val TRANSLUCENT_LAYER = setOf<EntityLayer>(EntityLayer.Translucent)
        const val HOST_RANDOM_SALT = 0x4D534746
        const val MOVEMENT_EPSILON_SQUARED = 1.0E-7
        const val MAX_REPLAY_AGE_TICKS = 2
    }
}
