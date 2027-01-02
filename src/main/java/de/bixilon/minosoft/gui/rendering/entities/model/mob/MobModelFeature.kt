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

package de.bixilon.minosoft.gui.rendering.entities.model.mob

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.CemEntityExpressionMath
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalFeature
import de.bixilon.minosoft.gui.rendering.entities.model.animator.HeadAnimator
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModelLayer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityLayer
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import de.bixilon.minosoft.gui.rendering.shader.SceneProgramFamily
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions
import kotlin.math.cos

/**
 * Moves the parts of a mob. The model is a standing adult, all offsets and angles are relative to that.
 *
 * @param babyHead a baby has a body half as big and the head of an adult, moved by this (in pixels). Null if it is just smaller.
 */
open class MobModelFeature<R : MobRenderer<*>>(
    protected val mob: R,
    model: BakedSkeletalModel,
    val layers: List<Layer> = emptyList(),
    babyHead: Vec3f? = null,
) : SkeletalFeature(mob, model) {
    private val head = instance.transform["head"]?.let { HeadAnimator(mob, it) }
    private val babyHead = babyHead?.div(BLOCK_SIZE)
    private val resourcePack = model.contentIdentity != null
    private val hasGlowing = layers.any { it.type.glowing }
    private var scale = MobRenderer.NORMAL_SCALE

    /** If the body is smaller than the head */
    private var smallBody = false

    override fun updatePosition() {
        super.updatePosition()
        if (mob.modelScale != scale) updateInstance()
        if (resourcePack) {
            head?.update()
            return
        }
        smallBody = babyHead != null && mob.isBaby
        if (smallBody) head?.transform?.matrix?.translateAssign(babyHead!!)
        head?.update(CemEntityExpressionMath.relativeHeadYaw(mob.info.headYaw, mob.info.bodyYaw).toFloat())
        updatePose()
    }

    override fun updateInstance() {
        super.updateInstance()
        scale = mob.modelScale
        instance.matrix.scaleAssign(scale)
    }

    /** Moves everything but the head */
    protected open fun updatePose() = Unit

    /** @param offset in blocks */
    protected fun TransformInstance?.pose(offset: Vec3f = Vec3f.EMPTY, pitch: Float = 0.0f, yaw: Float = 0.0f, roll: Float = 0.0f) {
        if (this == null) return
        matrix.apply {
            if (smallBody) scaleAssign(BABY_BODY_SCALE)
            translateAssign(offset)
            translateAssign(pivot)
            if (roll != 0.0f) rotateZAssign(roll)
            if (yaw != 0.0f) rotateYAssign(yaw)
            if (pitch != 0.0f) rotateXAssign(pitch)
            translateAssign(nPivot)
        }
    }

    /** Angle of a leg, the other one of the pair has the opposite */
    protected fun legSwing(): Float {
        val limb = mob.limb
        return (cos(limb.swing * SWING_SPEED) * SWING_ANGLE * limb.speed).toFloat()
    }

    override fun draw() {
        super.draw()
        if (layers.isEmpty()) return
        // same parts, just another texture: shader and transforms are still set
        val shader = manager.shader
        for (layer in layers) {
            if (layer.type.glowing) continue
            shader.tint = mob.layerTint(layer.type, modelTint(mob.light.value))
            layer.instance.model.mesh.draw()
        }
        if (!hasGlowing || hasShaderPack()) return
        // much faster than switching to a pass of its own for every mob
        shader.tint = ChatColors.WHITE.rgb()
        shader.unshaded = true
        for (layer in layers) if (layer.type.glowing) layer.instance.model.mesh.draw()
        shader.unshaded = false
    }

    override fun drawLayer(layer: EntityLayer) {
        super.drawLayer(layer)
        if (layer == EntityLayer.Translucent && hasGlowing && hasShaderPack()) drawGlowing()
    }

    private fun hasShaderPack() = manager.context.shaderPipeline.plan() != null

    /** Shader packs have their own program for glowing eyes */
    private fun drawGlowing() {
        val system = renderer.renderer.context.system
        val shader = manager.shader
        try {
            system.reset(
                blending = true,
                faceCulling = false,
                depthMask = false,
                sourceRGB = BlendingFunctions.ONE,
                destinationRGB = BlendingFunctions.ONE,
                sourceAlpha = BlendingFunctions.ONE,
                destinationAlpha = BlendingFunctions.ONE,
                depth = DepthFunctions.LESS_OR_EQUAL,
            )
            shader.withProgramFamily(SceneProgramFamily.ENTITY_EYES) {
                shader.tint = ChatColors.WHITE.rgb()
                for (layer in layers) {
                    if (layer.type.glowing) instance.drawMesh(shader, layer.instance.model.mesh, unshaded = true, eyesFog = true)
                }
            }
        } finally {
            system.reset()
        }
    }

    override fun unload() {
        super.unload()
        for (layer in layers) layer.instance.drop()
    }

    /** @param instance only keeps the model loaded, it is drawn with the pose of the mob */
    class Layer(val type: MobModelLayer, val instance: SkeletalInstance)

    companion object {
        const val SWING_SPEED = 0.6662
        const val SWING_ANGLE = 1.4
        private const val BABY_BODY_SCALE = 0.5f
    }
}
