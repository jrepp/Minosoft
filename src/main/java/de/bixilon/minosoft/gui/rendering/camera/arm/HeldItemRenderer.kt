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

package de.bixilon.minosoft.gui.rendering.camera.arm

import de.bixilon.minosoft.gui.rendering.models.item.AnimatedPartsItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemPartBlend
import de.bixilon.minosoft.gui.rendering.models.item.RetainedItemParts

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.TimeUtil
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderClock
import de.bixilon.minosoft.assets.model.skeletal.SkeletalModelTarget
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.data.container.equipment.EquipmentSlots
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.entities.entities.player.Arms
import de.bixilon.minosoft.data.entities.entities.player.PlayerEntity
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.entities.feature.block.BlockMeshBuilder
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalEntityEventConsumer
import de.bixilon.minosoft.gui.rendering.models.item.FlatItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemPredicateContext
import de.bixilon.minosoft.gui.rendering.models.item.ItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemRenderUtil.getModel
import de.bixilon.minosoft.gui.rendering.models.item.resolve
import de.bixilon.minosoft.gui.rendering.shader.SceneProgramFamily
import de.bixilon.minosoft.gui.rendering.shader.pipeline.IrisDrawState
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class HeldItemRenderer(private val context: RenderContext, private val geckoClockTicks: () -> Double = GeckoLibRenderClock::ticks) {
    private val shader = context.system.shader.create(minosoft("camera/held_item")) { HeldItemShader(it) }
    private var animated: RetainedItemParts? = null
    private var meshes: HeldItemMeshes? = null
    private var key: MeshKey? = null
    private var display = Mat4f()
    private var flat = false
    private var sprite = false
    private var skeletal: SkeletalInstance? = null
    private var skeletalKey: SkeletalKey? = null
    private var lastSkeletalDraw: ValueTimeMark = TimeUtil.NULL

    fun postInit() {
        shader.load()
    }

    fun draw(entity: PlayerEntity, slot: EquipmentSlots, arm: Arms, perspective: Mat4f, translucent: Boolean = false) {
        val stack = entity.equipment[slot] ?: return clear()
        context.shaderPipeline.withDrawState(IrisDrawState(item = stack.item.identifier)) {
            drawStack(entity, stack, arm, perspective, translucent)
        }
    }

    private fun drawStack(entity: PlayerEntity, stack: ItemStack, arm: Arms, perspective: Mat4f, translucent: Boolean) {
        val model = stack.item.getModel(context.session)?.resolve(
            stack,
            ItemPredicateContext.of(entity, stack, context.itemPredicates),
            FirstPersonItemTransform.displayPosition(arm),
        )
        val skeletalName = context.models.skeletal.contentModel(SkeletalModelTarget.ITEM, stack.item.identifier)
        val skeletalModel = skeletalName?.let(context.models.skeletal::get)
        if (skeletalModel != null) {
            drawSkeletal(entity, stack, arm, perspective, model, skeletalModel, translucent)
            return
        }
        clearSkeletal()
        model ?: return clear()
        if(model is AnimatedPartsItemRender) {
            drawAnimated(entity,stack,arm,perspective,model,translucent)
            return
        }
        if(animated!=null) clearMesh()
        ensureMesh(stack, arm, model)
        val meshes = this.meshes ?: return

        val matrix = FirstPersonItemTransform.create(arm, display, flat, entity.armSwing.progress(arm), sprite)
        if (!translucent) {
            meshes.opaque?.let { drawMesh(it, SceneProgramFamily.HAND, perspective, matrix) }
            return
        }
        meshes.translucent?.let { mesh ->
            try {
                context.system.reset(
                    blending = true,
                    depthMask = false,
                    sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                    destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                    sourceAlpha = BlendingFunctions.ONE,
                    destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                )
                drawMesh(mesh, SceneProgramFamily.HAND_WATER, perspective, matrix)
            } finally {
                context.system.reset()
            }
        }
    }

    private fun drawAnimated(entity: PlayerEntity, stack: ItemStack, arm: Arms, perspective: Mat4f, model: AnimatedPartsItemRender, translucent: Boolean) {
        val key=MeshKey(stack,arm,model)
        if(this.key!=key || animated==null) {
            clear()
            val candidate=RetainedItemParts(context,model,stack,context.tints.getItemTint(stack))
            candidate.load()
            animated=candidate; this.key=key; display=display(model,stack,arm); flat=false
        }
        val parts=animated ?: return
        if(!translucent) parts.prepare(stack)
        val matrix=FirstPersonItemTransform.create(arm,display,false,entity.armSwing.progress(arm))
        try {
            if(translucent) context.system.reset(blending=true,depthMask=false,sourceRGB=BlendingFunctions.SOURCE_ALPHA,destinationRGB=BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,sourceAlpha=BlendingFunctions.ONE,destinationAlpha=BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
            parts.drawMaterials(matrix,translucent) { mesh,pose,blend ->
                if(translucent) context.system.setBlendFunction(sourceRGB=if(blend==ItemPartBlend.PREMULTIPLIED) BlendingFunctions.ONE else BlendingFunctions.SOURCE_ALPHA,destinationRGB=BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,sourceAlpha=BlendingFunctions.ONE,destinationAlpha=BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
                drawMesh(mesh,if(translucent) SceneProgramFamily.HAND_WATER else SceneProgramFamily.HAND,perspective,pose)
            }
        } finally { if(translucent) context.system.reset() }
    }

    private fun drawSkeletal(
        entity: PlayerEntity,
        stack: ItemStack,
        arm: Arms,
        perspective: Mat4f,
        vanilla: ItemRender?,
        model: BakedSkeletalModel,
        translucent: Boolean,
    ) {
        if (translucent) {
            // Animation/events and the base draw run once in the opaque phase.
            // Reuse that prepared pose for the later material layers.
            if (skeletalKey != SkeletalKey(stack, arm, model)) return
            val instance = skeletal ?: return
            val shader = context.skeletal.shader
            shader.viewProjectionMatrix = perspective
            drawSkeletalLayers(instance, shader, translucent = true)
            return
        }
        clearMesh()
        val key = SkeletalKey(stack, arm, model)
        if (skeletalKey != key) {
            clearSkeletal()
            val instance = model.createInstance(context)
            val renderer = entity.renderer
            if (renderer != null) {
                val events = SkeletalEntityEventConsumer(renderer, instance)
                instance.neutralAnimation.eventConsumer = events::dispatch
                instance.contentAnimation.eventConsumer = events::dispatch
            }
            instance.load()
            skeletal = instance
            skeletalKey = key
            display = display(vanilla, stack, arm)
            flat = vanilla?.isFlat(stack) == true
            sprite = vanilla?.isSprite(stack) == true
        }
        val instance = skeletal ?: return
        val time = now()
        val delta = if (lastSkeletalDraw == TimeUtil.NULL) Duration.ZERO else time - lastSkeletalDraw
        lastSkeletalDraw = time
        instance.transform.reset()
        instance.animation.draw(delta)
        val velocity = entity.physics.velocity
        val state = SkeletalAnimationState(
            animationClockTicks = geckoClockTicks(),
            ageSeconds = entity.age.coerceAtLeast(0) / 20.0f,
            moving = velocity.x * velocity.x + velocity.z * velocity.z > MOVEMENT_EPSILON_SQUARED,
            data = mapOf(
                "query.is_on_ground" to if (entity.physics.onGround) 1.0 else 0.0,
                "query.is_in_water" to if (entity.physics.inWater) 1.0 else 0.0,
            ),
        )
        instance.contentAnimation.updateState(state)
        if (instance.contentAnimation.active) {
            instance.contentAnimation.draw(delta, state)
        } else {
            instance.neutralAnimation.draw(delta)
        }
        instance.matrix.set(FirstPersonItemTransform.create(arm, display, flat, entity.armSwing.progress(arm), sprite))
        instance.transform.transform(instance.matrix.unsafe)
        if (instance.contentAnimation.active) {
            instance.contentAnimation.dispatchEvents()
        } else {
            instance.neutralAnimation.dispatchEvents()
        }

        val shader = context.skeletal.shader
        shader.viewProjectionMatrix = perspective
        instance.draw(ChatColors.WHITE.rgb())
        drawSkeletalLayers(instance, shader, translucent = false)
    }

    private fun ensureMesh(stack: ItemStack, arm: Arms, model: ItemRender) {
        val key = MeshKey(stack, arm, model)
        if (this.key == key) return
        clear()

        val opaque = BlockMeshBuilder(context)
        val translucent = BlockMeshBuilder(context)
        model.render(
            Vec3f.EMPTY,
            HeldItemMaterialConsumer(opaque, translucent),
            stack,
            context.tints.getItemTint(stack),
        )
        val meshes = HeldItemMeshes(
            opaque = opaque.bakeIfPresent(),
            translucent = translucent.bakeIfPresent(),
        )
        meshes.load()

        this.key = key
        this.meshes = meshes
        this.display = display(model, stack, arm)
        this.flat = model.isFlat(stack)
        this.sprite = model.isSprite(stack)
    }

    private fun BlockMeshBuilder.bakeIfPresent(): Mesh? {
        if (_data?.isEmpty != false) {
            drop()
            return null
        }
        return bake()
    }

    private fun drawMesh(mesh: Mesh, family: SceneProgramFamily, perspective: Mat4f, matrix: Mat4f) {
        shader.withProgramFamily(family) {
            shader.viewProjectionMatrix = perspective
            shader.matrix = matrix
            shader.tint = ChatColors.WHITE.rgb()
            HeldItemRasterState.draw(context.system, flat) { mesh.draw() }
        }
    }

    private fun display(model: ItemRender?, stack: ItemStack, arm: Arms): Mat4f {
        model ?: return Mat4f()
        val display = model.getDisplay(FirstPersonItemTransform.displayPosition(arm), stack)
            ?: model.getDisplay(FirstPersonItemTransform.displayPosition(Arms.RIGHT), stack)
            ?: return Mat4f()
        return FirstPersonItemTransform.displayMatrix(display, arm)
    }

    fun unload() {
        clear()
    }

    private fun clear() {
        clearMesh()
        clearSkeletal()
        this.display = Mat4f()
        this.flat = false
    }

    private fun clearMesh() {
        val oldParts=animated; animated=null
        val oldMeshes=meshes; meshes=null; key=null
        var failure: Throwable?=null
        try { oldParts?.close() } catch(error: Throwable) { failure=error }
        try { oldMeshes?.unload() } catch(error: Throwable) { failure?.addSuppressed(error) ?: run { failure=error } }
        failure?.let { throw it }
    }

    private fun clearSkeletal() {
        val skeletal = this.skeletal
        this.skeletal = null
        this.skeletalKey = null
        this.lastSkeletalDraw = TimeUtil.NULL
        if (skeletal != null) {
            skeletal.neutralAnimation.clearEvents()
            skeletal.contentAnimation.clearEvents()
            when (skeletal.state) {
                SkeletalModelStates.PREPARING -> skeletal.drop()
                SkeletalModelStates.LOADED -> skeletal.unload()
                SkeletalModelStates.UNLOADED -> Unit
            }
        }
    }

    private fun drawSkeletalLayers(
        instance: SkeletalInstance,
        shader: de.bixilon.minosoft.gui.rendering.skeletal.shader.SkeletalShader,
        translucent: Boolean,
    ) {
        if (instance.model.renderLayers.isEmpty()) return
        try {
            for ((name, layer) in instance.model.renderLayers) {
                if ((layer.blend != SkeletalRenderLayerBlend.OPAQUE && layer.blend != SkeletalRenderLayerBlend.CUTOUT_NO_CULL) != translucent) continue
                val visibleLayer = instance.contentAnimation.renderLayer(name, layer.registrationId) ?: continue
                when (layer.blend) {
                    SkeletalRenderLayerBlend.OPAQUE -> context.system.reset(
                        faceCulling = false,
                        depth = DepthFunctions.EQUAL,
                    )
                    SkeletalRenderLayerBlend.TRANSLUCENT -> context.system.reset(
                        blending = true,
                        faceCulling = false,
                        depthMask = false,
                        sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                        destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                        sourceAlpha = BlendingFunctions.ONE,
                        destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                        depth = DepthFunctions.EQUAL,
                    )
                    SkeletalRenderLayerBlend.ADDITIVE -> context.system.reset(
                        blending = true,
                        faceCulling = false,
                        depthMask = false,
                        sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                        destinationRGB = BlendingFunctions.ONE,
                        sourceAlpha = BlendingFunctions.ONE,
                        destinationAlpha = BlendingFunctions.ONE,
                        depth = DepthFunctions.EQUAL,
                    )
                    SkeletalRenderLayerBlend.CUTOUT_NO_CULL -> context.system.reset(
                        faceCulling = false,
                        depth = DepthFunctions.LESS_OR_EQUAL,
                    )
                    SkeletalRenderLayerBlend.EYES -> context.system.reset(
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
                    shader.tint = ChatColors.WHITE.rgb()
                    instance.drawMesh(shader, layer.mesh, visibleLayer.alphaCutoff, preserveZeroAlpha = layer.blend == SkeletalRenderLayerBlend.EYES, unshaded = layer.blend == SkeletalRenderLayerBlend.EYES)
                }
                if ((layer.blend == SkeletalRenderLayerBlend.OPAQUE || layer.blend == SkeletalRenderLayerBlend.CUTOUT_NO_CULL)) {
                    shader.use()
                    drawLayer()
                } else {
                    shader.withProgramFamily(SceneProgramFamily.HAND_WATER, drawLayer)
                }
            }
        } finally {
            context.system.reset()
        }
    }

    private data class MeshKey(
        val stack: ItemStack,
        val arm: Arms,
        val model: ItemRender,
    )

    private data class SkeletalKey(
        val stack: ItemStack,
        val arm: Arms,
        val model: BakedSkeletalModel,
    )

    private data class HeldItemMeshes(
        val opaque: Mesh?,
        val translucent: Mesh?,
    ) {
        fun load() {
            opaque?.load()
            translucent?.load()
        }

        fun unload() {
            listOfNotNull(opaque, translucent).forEach { mesh ->
                when (mesh.state) {
                    MeshStates.PREPARING -> mesh.drop()
                    MeshStates.LOADED -> mesh.unload()
                    MeshStates.UNLOADED -> Unit
                }
            }
        }
    }

    private companion object {
        const val MOVEMENT_EPSILON_SQUARED = 1.0E-7
    }
}
