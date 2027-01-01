/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.entities.feature.item

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.gui.rendering.models.item.AnimatedPartsItemRender
import de.bixilon.minosoft.gui.rendering.models.item.RetainedItemParts
import de.bixilon.minosoft.gui.rendering.models.item.ItemPartBlend
import de.bixilon.minosoft.gui.rendering.models.item.RetainedItemPartsOwner

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderClock
import de.bixilon.minosoft.assets.model.skeletal.SkeletalModelTarget
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayerBlend
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.entities.entities.display.ItemDisplayEntity
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.gui.rendering.entities.feature.EntityRenderStateKey
import de.bixilon.minosoft.gui.rendering.entities.feature.EntityRenderStateKeys
import de.bixilon.minosoft.gui.rendering.entities.feature.block.BlockMeshBuilder
import de.bixilon.minosoft.gui.rendering.entities.feature.block.BlockShader
import de.bixilon.minosoft.gui.rendering.entities.feature.item.ItemFeature.ItemRenderDistance.Companion.getCount
import de.bixilon.minosoft.gui.rendering.entities.feature.mesh.MeshedFeature
import de.bixilon.minosoft.gui.rendering.entities.outline.EntityOutlineFeature
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalEntityEventConsumer
import de.bixilon.minosoft.gui.rendering.entities.renderer.EntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.ContentModelReloadable
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityLayer
import de.bixilon.minosoft.gui.rendering.models.item.ItemPredicateContext
import de.bixilon.minosoft.gui.rendering.models.item.ItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemRenderUtil.getModel
import de.bixilon.minosoft.gui.rendering.models.item.resolve
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.shader.SceneProgramFamily
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationSnapshot
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.util.Backports.nextFloatPort
import de.bixilon.minosoft.data.text.formatting.color.Colors
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import java.util.*
import kotlin.time.Duration

open class ItemFeature(
    renderer: EntityRenderer<*>,
    stack: ItemStack?,
    display: DisplayPositions,
    val many: Boolean = true,
    private val geckoClockTicks: () -> Double = GeckoLibRenderClock::ticks,
) : MeshedFeature<Mesh>(renderer, EntityRenderStateKeys.ITEM_BLOCK), ContentModelReloadable, EntityOutlineFeature {
    override val renderStateKey: EntityRenderStateKey
        get() = if (skeletal == null) EntityRenderStateKeys.ITEM_BLOCK else EntityRenderStateKeys.ITEM_SKELETAL
    override val castsShadow get() = !characterAdditive
    private var characterAdditive = isCharacterAdditive(stack)
    var display: DisplayPositions = display
        set(value) {
            if (field == value) return
            field = value
            unload = true
        }
    private var matrix = MMat4f()
    private var displayMatrix = Mat4f.EMPTY
    private var distance: ItemRenderDistance? = null
    private val animated=RetainedItemPartsOwner { renderer.renderer.retirementQueue += it }
    private var resolvedModel: ItemRender? = null
    private var skeletal: SkeletalInstance? = null
    private var pendingAnimation: SkeletalAnimationSnapshot? = null
    var stack: ItemStack? = stack
        set(value) {
            if (field == value) return
            field = value
            characterAdditive = isCharacterAdditive(value)
            unload = true
        }

    override val layer get() = EntityLayer.Translucent // TODO

    private fun isCharacterAdditive(stack: ItemStack?): Boolean =
        renderer.entity is ItemDisplayEntity && stack?.nbt?.nbt?.get("minosoft:character_material") == "additive"

    override fun update(delta: Duration) {
        val stack = this.stack
        updateResolvedModel(stack)
        updateDistance()
        super.update(delta)

        if (this.mesh == null && this.skeletal == null && animated.current==null) {
            stack ?: return unload()
            val model = resolvedModel
            if (!createSkeletal(stack, model) && model != null) {
                if(model is AnimatedPartsItemRender) {
                    displayMatrix=model.getDisplay(display,stack)?.matrix ?: Mat4f.EMPTY
                    animated.install(RetainedItemParts(renderer.renderer.context,model,stack,renderer.renderer.context.tints.getItemTint(stack),partCopyOffsets(stack)))
                    unload=false
                } else createMesh(stack,model)
            }
        }
        updateMatrix()
        updateSkeletal(delta)
    }

    private fun updateResolvedModel(stack: ItemStack?) {
        val context = renderer.renderer.context
        val model = stack?.item?.getModel(context.session)?.resolve(
            stack,
            ItemPredicateContext.of(renderer.entity, stack, context.itemPredicates),
            display,
        )
        if (model === resolvedModel) return
        resolvedModel = model
        unload = true
    }

    private fun updateDistance() {
        val distance = ItemRenderDistance.of(renderer.distance2)
        if (distance == this.distance) return
        unload = true
        this.distance = distance
    }

    private fun partCopyOffsets(stack: ItemStack): List<Vec3f> {
        val count=if(many) distance?.getCount(stack.count) ?: 1 else 1
        val spread=minOf(.1f,count/30f)
        val random=Random(1234567890123456789L)
        return List(count.coerceAtLeast(1)) { index ->
            if(index==0) Vec3f.EMPTY else Vec3f(random.nextFloatPort(-spread,spread),random.nextFloatPort(-spread,spread),random.nextFloatPort(-spread,spread))
        }
    }

    private fun createMesh(stack: ItemStack, model: ItemRender) {
        val distance = this.distance ?: return
        val display = model.getDisplay(display, stack)
        this.displayMatrix = display?.matrix ?: Mat4f.EMPTY
        val mesh = BlockMeshBuilder(renderer.renderer.context)
        val offset = MVec3f()

        val tint = renderer.renderer.context.tints.getItemTint(stack)

        val count = if (many) distance.getCount(stack.count) else 1
        val spread = minOf(0.1f, count / 30.0f)

        model.render(offset.unsafe, mesh, stack, tint) // 0 without offset

        if (count > 1) {
            val random = Random(1234567890123456789L)
            for (i in 0 until count - 1) {
                offset.x = random.nextFloatPort(-spread, spread)
                offset.y = random.nextFloatPort(-spread, spread)
                offset.z = random.nextFloatPort(-spread, spread)

                model.render(offset.unsafe, mesh, stack, tint)
            }
        }
        // TODO: enchantment glint, ...

        this.mesh = mesh.bake()
    }

    private fun createSkeletal(stack: ItemStack, vanilla: ItemRender?): Boolean {
        val models = renderer.renderer.context.models.skeletal
        val name = models.contentModel(SkeletalModelTarget.ITEM, stack.item.identifier) ?: return false
        val model = models[name] ?: return false
        val instance = model.createInstance(renderer.renderer.context)
        val events = SkeletalEntityEventConsumer(renderer, instance)
        instance.neutralAnimation.eventConsumer = events::dispatch
        instance.contentAnimation.eventConsumer = events::dispatch
        pendingAnimation?.let(instance.contentAnimation::restore)
        pendingAnimation = null
        skeletal = instance
        unload = false

        displayMatrix = vanilla?.getDisplay(display, stack)?.matrix ?: Mat4f.EMPTY
        return true
    }

    private fun updateMatrix() {
        val matrix = this.matrix

        matrix.set(renderer.matrix.unsafe)
        matrix *= displayMatrix

        matrix.apply {
            translateXAssign(-0.5f)
            translateZAssign(-0.5f)
        }
    }

    private fun updateSkeletal(delta: Duration) {
        val skeletal = this.skeletal ?: return
        skeletal.transform.reset()
        skeletal.animation.draw(delta)
        val entity = renderer.entity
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
        skeletal.contentAnimation.updateState(state)
        if (skeletal.contentAnimation.active) {
            skeletal.contentAnimation.draw(delta, state)
        } else {
            skeletal.neutralAnimation.draw(delta)
        }
        skeletal.matrix.set(matrix.unsafe)
        skeletal.transform.transform(skeletal.matrix.unsafe)
        if (skeletal.contentAnimation.active) {
            skeletal.contentAnimation.dispatchEvents()
        } else {
            skeletal.neutralAnimation.dispatchEvents()
        }
    }

    override fun prepare() {
        super<MeshedFeature>.prepare()
        animated.current?.load()
        val skeletal = this.skeletal ?: return
        if (skeletal.state == SkeletalModelStates.PREPARING) skeletal.load()
    }

    private fun drawAnimated(shader: BlockShader) {
        val parts=animated.current ?: return
        shader.withProgramFamily(SceneProgramFamily.ENTITY) {
            shader.tint=renderer.light.value
            val system=renderer.renderer.context.system
            try {
                for(translucent in listOf(false,true)) parts.drawMaterials(matrix.unsafe,translucent) { mesh,pose,blend ->
                    system.reset(blending=translucent,depthMask=!translucent,sourceRGB=if(blend==ItemPartBlend.PREMULTIPLIED) BlendingFunctions.ONE else BlendingFunctions.SOURCE_ALPHA,destinationRGB=BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,sourceAlpha=BlendingFunctions.ONE,destinationAlpha=BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
                    shader.matrix=pose; mesh.draw()
                }
            } finally { system.set(layer.settings) }
        }
    }

    override fun draw() {
        animated.current?.let { parts ->
            stack?.let(parts::prepare)
            renderer.renderer.context.system.set(layer.settings)
            drawAnimated(renderer.renderer.features.block.shader)
            return
        }
        val skeletal = this.skeletal
        if (skeletal == null) {
            super.draw()
            return
        }
        val tint = renderer.light.value
        skeletal.draw(tint)
        drawGeckoRenderLayers(skeletal)
    }

    override fun draw(mesh: Mesh) {
        val system = renderer.renderer.context.system
        system.set(layer.settings)
        val shader = renderer.renderer.features.block.shader
        if (!characterAdditive) {
            draw(mesh, shader)
            return
        }
        try {
            system.reset(
                blending = true,
                faceCulling = false,
                depthMask = false,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                destinationRGB = BlendingFunctions.ONE,
                sourceAlpha = BlendingFunctions.ONE,
                destinationAlpha = BlendingFunctions.ONE,
            )
            draw(mesh, shader)
        } finally {
            system.set(layer.settings)
        }
    }


    protected open fun draw(mesh: Mesh, shader: BlockShader) {
        // Ordinary item-model quads share the retained block-feature vertex
        // layout, but Iris classifies dropped and display items as entity
        // geometry. Preserve the physical ABI while selecting the entity
        // program family instead of masquerading as a moving block.
        shader.withProgramFamily(SceneProgramFamily.ENTITY) {
            shader.matrix = matrix.unsafe
            shader.tint = renderer.light.value
            mesh.draw()
        }
    }

    override fun drawOutline(color: RGBAColor) {
        val context = renderer.renderer.context
        val system = context.system
        try {
            system.reset(depthTest = false, blending = false, faceCulling = false, depthMask = false)
            val skeletal = this.skeletal
            if (skeletal != null) {
                val shader = context.skeletal.shader
                shader.outlineColor = color
                skeletal.draw(shader)
                for ((name, layer) in skeletal.model.renderLayers) {
                    val visibleLayer = skeletal.contentAnimation.renderLayer(name, layer.registrationId) ?: continue
                    skeletal.drawMesh(shader, layer.mesh, visibleLayer.alphaCutoff)
                }
            } else {
                val shader = renderer.renderer.features.block.shader
                shader.outlineColor = color
                if(animated.current!=null) drawAnimated(shader) else this.mesh?.let { draw(it,shader) }
            }
        } finally {
            context.skeletal.shader.outlineColor = Colors.TRANSPARENT
            renderer.renderer.features.block.shader.outlineColor = Colors.TRANSPARENT
            system.reset(depthTest = false, blending = false, faceCulling = false, depthMask = false)
        }
    }

    override fun unload() {
        this.displayMatrix = Mat4f.EMPTY
        var failure: Throwable?=null
        for(close in listOf({ animated.close() },{ releaseSkeletal(enqueue=false) },{ super<MeshedFeature>.unload() })) {
            try { close() } catch(error: Throwable) { failure?.addSuppressed(error) ?: run { failure=error } }
        }
        failure?.let { throw it }
    }

    override fun enqueueUnload() {
        val release = unload
        super.enqueueUnload()
        if (release) { animated.retire(); releaseSkeletal(enqueue = true) }
    }

    override fun reloadContentModel() {
        pendingAnimation = skeletal?.contentAnimation?.snapshot()
        unload = true
    }

    private fun releaseSkeletal(enqueue: Boolean) {
        val skeletal = this.skeletal ?: return
        this.skeletal = null
        skeletal.neutralAnimation.clearEvents()
        skeletal.contentAnimation.clearEvents()
        val release = {
            when (skeletal.state) {
                SkeletalModelStates.PREPARING -> skeletal.drop()
                SkeletalModelStates.LOADED -> skeletal.unload()
                SkeletalModelStates.UNLOADED -> Unit
            }
        }
        if (enqueue && skeletal.state == SkeletalModelStates.LOADED) {
            renderer.renderer.retirementQueue += release
        } else {
            release()
        }
    }

    private fun drawGeckoRenderLayers(skeletal: SkeletalInstance) {
        if (skeletal.model.renderLayers.isEmpty()) return
        val system = renderer.renderer.context.system
        val shader = renderer.renderer.context.skeletal.shader
        val tint = renderer.light.value
        try {
            for ((name, layer) in skeletal.model.renderLayers) {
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
                shader.tint = if (layer.fullBright) ChatColors.WHITE.rgb() else tint
                skeletal.drawMesh(shader, layer.mesh, visibleLayer.alphaCutoff, preserveZeroAlpha = layer.blend == SkeletalRenderLayerBlend.EYES, unshaded = layer.blend == SkeletalRenderLayerBlend.EYES)
            }
        } finally {
            system.reset()
        }
    }

    private companion object {
        const val MOVEMENT_EPSILON_SQUARED = 1.0E-7
    }

    private enum class ItemRenderDistance(distance: Double) {
        CLOSE(10.0),
        MID(20.0),
        FAR(30.0),
        EXTREME(48.0),
        ;

        val distance = distance * distance

        companion object {
            fun of(distance: Double) = when {
                distance < CLOSE.distance -> CLOSE
                distance < MID.distance -> MID
                distance < FAR.distance -> FAR
                distance < EXTREME.distance -> EXTREME
                else -> null
            }

            fun ItemRenderDistance.getCount(count: Int) = when (this) {
                CLOSE -> when {
                    count <= 12 -> count
                    else -> 16
                }

                MID -> when {
                    count <= 4 -> count
                    count < 16 -> 5
                    count < 32 -> 6
                    count < 48 -> 7
                    else -> 8
                }

                FAR -> when {
                    count <= 2 -> count
                    count < 32 -> 3
                    else -> 4
                }

                EXTREME -> when {
                    count <= 1 -> count
                    count <= 32 -> 1
                    else -> 2
                }
            }
        }
    }
}
