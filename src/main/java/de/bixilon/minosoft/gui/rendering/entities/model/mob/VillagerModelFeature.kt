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

import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel

class VillagerModelFeature<R : MobRenderer<*>>(villager: R, model: BakedSkeletalModel, layers: List<Layer>) : MobModelFeature<R>(villager, model, layers) {
    private val leftLeg = instance.transform["left_leg"]
    private val rightLeg = instance.transform["right_leg"]

    override fun updatePose() {
        val swing = legSwing() * 0.5f // the robe is in the way
        leftLeg.pose(pitch = -swing)
        rightLeg.pose(pitch = swing)
    }
}
