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

import de.bixilon.kutil.primitive.FloatUtil.rad
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.CemEntityExpressionMath
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.SkeletonRenderer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SkeletonModelFeature(skeleton: SkeletonRenderer<*>, model: BakedSkeletalModel, layers: List<Layer>) : MobModelFeature<SkeletonRenderer<*>>(skeleton, model, layers) {
    private val leftArm = instance.transform["left_arm"]
    private val rightArm = instance.transform["right_arm"]
    private val leftLeg = instance.transform["left_leg"]
    private val rightLeg = instance.transform["right_leg"]

    override fun updatePose() {
        val swing = legSwing()
        // slightly turned, or the trousers of a stray flicker where they overlap
        leftLeg.pose(pitch = -swing, yaw = LEG_TURN, roll = LEG_TURN)
        rightLeg.pose(pitch = swing, yaw = -LEG_TURN, roll = -LEG_TURN)

        // never stands completely still
        val age = mob.entity.age + mob.info.partialTick
        val roll = cos(age * 0.09f) * 0.05f + 0.05f
        val pitch = sin(age * 0.067f) * 0.05f

        when (mob.arms) {
            SkeletonRenderer.ArmPose.HANGING -> {
                val arms = swing * ARM_SWING
                arms(arms - pitch, 0.0f, -arms + pitch, 0.0f, roll)
            }
            SkeletonRenderer.ArmPose.REACHING -> arms(FORWARD - pitch, -REACHING_YAW, FORWARD + pitch, REACHING_YAW, roll)
            SkeletonRenderer.ArmPose.AIMING -> {
                // the arms follow the eyes
                val headPitch = mob.info.rotation.pitch.rad
                val headYaw = -CemEntityExpressionMath.relativeHeadYaw(mob.info.headYaw, mob.info.bodyYaw).toFloat().rad
                arms(FORWARD + headPitch - pitch, headYaw - AIMING_LEFT_YAW, FORWARD + headPitch + pitch, headYaw + AIMING_RIGHT_YAW, roll)
            }
        }
    }

    private fun arms(leftPitch: Float, leftYaw: Float, rightPitch: Float, rightYaw: Float, roll: Float) {
        leftArm.arm(leftPitch, leftYaw, roll)
        rightArm.arm(rightPitch, rightYaw, -roll)
    }

    private fun TransformInstance?.arm(pitch: Float, yaw: Float, roll: Float) = pose(pitch = pitch, yaw = yaw, roll = roll)

    private companion object {
        const val FORWARD = -(PI / 2.0).toFloat()
        const val ARM_SWING = 1.0f / 1.4f
        const val LEG_TURN = 0.005f
        const val REACHING_YAW = 0.1f
        const val AIMING_LEFT_YAW = 0.5f
        const val AIMING_RIGHT_YAW = 0.1f
    }
}
