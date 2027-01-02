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

package de.bixilon.minosoft.gui.rendering.entities.model.animal

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import de.bixilon.minosoft.data.entities.entities.animal.Wolf
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.CemEntityExpressionMath
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.AnimalRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.WolfRenderer
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import kotlin.math.PI
import kotlin.math.cos

/** Moves the parts of a wolf. The model is a standing adult, all offsets and angles are relative to that. */
class WolfModelFeature(
    private val wolf: WolfRenderer,
    model: BakedSkeletalModel,
    collar: BakedSkeletalModel? = null,
) : AnimalModelFeature<AnimalRenderer<Wolf>>(wolf, model) {
    private val headPart = instance.transform["head"]
    private val body = instance.transform["body"]
    private val upperBody = instance.transform["upper_body"]
    private val tail = instance.transform["tail"]
    private val frontLeft = instance.transform["front_left"]
    private val frontRight = instance.transform["front_right"]
    private val hindLeft = instance.transform["hind_left"]
    private val hindRight = instance.transform["hind_right"]

    /** Only keeps the model loaded, it is drawn with the pose of the wolf */
    val collar = collar?.createInstance(wolf.renderer.context)

    override val headYaw get() = CemEntityExpressionMath.relativeHeadYaw(renderer.info.headYaw, renderer.info.bodyYaw).toFloat()

    override fun updatePosition() {
        val baby = wolf.entity.isBaby
        if (baby) headPart?.matrix?.translateAssign(BABY_HEAD) // the head of a puppy is as big as the one of an adult
        super.updatePosition()

        val limb = wolf.limb
        val swing = (cos(limb.swing * SWING_SPEED) * SWING_ANGLE * limb.speed).toFloat()
        val tailSwing = if (wolf.angry) 0.0f else -swing
        val tailPitch = wolf.tail - WILD_TAIL

        if (wolf.sitting) {
            body.pose(baby, SITTING_BODY, SITTING_BODY_PITCH)
            upperBody.pose(baby, SITTING_UPPER_BODY, SITTING_UPPER_BODY_PITCH)
            tail.pose(baby, SITTING_TAIL, tailPitch, tailSwing)
            frontLeft.pose(baby, SITTING_FRONT, SITTING_FRONT_PITCH)
            frontRight.pose(baby, SITTING_FRONT, SITTING_FRONT_PITCH)
            hindLeft.pose(baby, SITTING_HIND, SITTING_HIND_PITCH)
            hindRight.pose(baby, SITTING_HIND, SITTING_HIND_PITCH)
        } else {
            body.pose(baby)
            upperBody.pose(baby)
            tail.pose(baby, pitch = tailPitch, yaw = tailSwing)
            // diagonal legs move together
            frontLeft.pose(baby, pitch = swing)
            frontRight.pose(baby, pitch = -swing)
            hindLeft.pose(baby, pitch = -swing)
            hindRight.pose(baby, pitch = swing)
        }
    }

    override fun draw() {
        super.draw()
        val collar = this.collar ?: return
        // same geometry, just dyed: shader and transforms of the wolf are still set
        manager.shader.tint = modelTint(wolf.light.value) * wolf.collarColor
        collar.model.mesh.draw()
    }

    override fun unload() {
        super.unload()
        collar?.drop()
    }

    private fun TransformInstance?.pose(baby: Boolean, offset: Vec3f = Vec3f.EMPTY, pitch: Float = 0.0f, yaw: Float = 0.0f) {
        if (this == null) return
        matrix.apply {
            if (baby) scaleAssign(BABY_BODY_SCALE)
            translateAssign(offset)
            translateAssign(pivot)
            rotateYAssign(yaw)
            rotateXAssign(pitch)
            translateAssign(nPivot)
        }
    }

    companion object {
        val WILD_TAIL = (PI / 5.0).toFloat()
        const val ANGRY_TAIL = 1.5393804f

        private const val SWING_SPEED = 0.6662
        private const val SWING_ANGLE = 1.4

        private const val BABY_BODY_SCALE = 0.5f
        private val BABY_HEAD = Vec3f(0.0f, -5.0f, -2.0f) / BLOCK_SIZE

        private val SITTING_BODY = Vec3f(0.0f, -4.0f, 2.0f) / BLOCK_SIZE
        private val SITTING_BODY_PITCH = (-45.0f).rad
        private val SITTING_UPPER_BODY = Vec3f(0.0f, -2.0f, 0.0f) / BLOCK_SIZE
        private val SITTING_UPPER_BODY_PITCH = (-18.0f).rad
        private val SITTING_TAIL = Vec3f(0.0f, -9.0f, 2.0f) / BLOCK_SIZE
        private val SITTING_FRONT = Vec3f(0.01f, -1.0f, 0.0f) / BLOCK_SIZE // not in the same plane as the body
        private val SITTING_FRONT_PITCH = (-27.0f).rad
        private val SITTING_HIND = Vec3f(0.0f, -6.7f, 5.0f) / BLOCK_SIZE
        private val SITTING_HIND_PITCH = (-90.0f).rad

        /** A tamed wolf shows its health with the tail. */
        fun tamedTail(health: Double, maxHealth: Double): Float {
            if (maxHealth <= 0.0) return WILD_TAIL
            val missing = ((maxHealth - health) / maxHealth).coerceIn(0.0, 1.0)
            return ((0.55 - missing * 0.4) * PI).toFloat()
        }
    }
}
