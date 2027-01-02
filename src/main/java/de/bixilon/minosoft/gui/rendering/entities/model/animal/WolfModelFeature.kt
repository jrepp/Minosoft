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
import de.bixilon.minosoft.gui.rendering.entities.model.mob.QuadrupedModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.WolfRenderer
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import kotlin.math.PI

class WolfModelFeature(
    wolf: WolfRenderer,
    model: BakedSkeletalModel,
    layers: List<Layer>,
) : QuadrupedModelFeature<WolfRenderer>(wolf, model, layers, BABY_HEAD) {
    private val upperBody = instance.transform["upper_body"]
    private val tail = instance.transform["tail"]

    override fun updatePose() {
        val tailSwing = if (mob.angry) 0.0f else -legSwing()
        val tailPitch = mob.tail - WILD_TAIL

        if (mob.sitting) {
            body.pose(SITTING_BODY, SITTING_BODY_PITCH)
            upperBody.pose(SITTING_UPPER_BODY, SITTING_UPPER_BODY_PITCH)
            tail.pose(SITTING_TAIL, tailPitch, tailSwing)
            frontLeft.pose(SITTING_FRONT, SITTING_FRONT_PITCH)
            frontRight.pose(SITTING_FRONT, SITTING_FRONT_PITCH)
            hindLeft.pose(SITTING_HIND, SITTING_HIND_PITCH)
            hindRight.pose(SITTING_HIND, SITTING_HIND_PITCH)
        } else {
            super.updatePose()
            upperBody.pose()
            tail.pose(pitch = tailPitch, yaw = tailSwing)
        }
    }

    companion object {
        val WILD_TAIL = (PI / 5.0).toFloat()
        const val ANGRY_TAIL = 1.5393804f

        private val BABY_HEAD = Vec3f(0.0f, -5.0f, -2.0f)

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
