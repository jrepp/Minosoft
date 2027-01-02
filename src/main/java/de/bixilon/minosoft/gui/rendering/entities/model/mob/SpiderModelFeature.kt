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

import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.SpiderRenderer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class SpiderModelFeature(spider: SpiderRenderer<*>, model: BakedSkeletalModel, layers: List<Layer>) : MobModelFeature<SpiderRenderer<*>>(spider, model, layers) {
    private val legs = LEGS.map { LegPair(it, instance.transform["${it.name}_left"], instance.transform["${it.name}_right"]) }

    override fun updatePose() {
        val limb = mob.limb
        for ((leg, left, right) in legs) {
            val phase = limb.swing * SWING_SPEED
            val yaw = (leg.yaw - cos(phase * 2.0 + leg.phase) * STEP * limb.speed).toFloat()
            val lift = (leg.roll - abs(sin(phase + leg.phase) * STEP) * limb.speed).toFloat()
            left.pose(yaw = yaw, roll = -lift)
            right.pose(yaw = -yaw, roll = lift)
        }
    }

    /**
     * @param yaw how far the leg points to the back
     * @param roll how steep it goes down
     */
    private class Leg(val name: String, val yaw: Double, val roll: Double, val phase: Double)
    private data class LegPair(val leg: Leg, val left: TransformInstance?, val right: TransformInstance?)

    private companion object {
        const val STEP = 0.4
        const val MIDDLE_ROLL = 0.58119464
        val LEGS = listOf(
            Leg("hind", PI / 4, PI / 4, 0.0),
            Leg("middle_hind", PI / 8, MIDDLE_ROLL, PI),
            Leg("middle_front", -PI / 8, MIDDLE_ROLL, PI / 2),
            Leg("front", -PI / 4, PI / 4, PI * 3 / 2),
        )
    }
}
