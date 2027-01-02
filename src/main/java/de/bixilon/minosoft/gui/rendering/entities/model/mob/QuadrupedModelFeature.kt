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
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel

/** Walks on four legs */
open class QuadrupedModelFeature<R : MobRenderer<*>>(
    mob: R,
    model: BakedSkeletalModel,
    layers: List<Layer> = emptyList(),
    babyHead: Vec3f? = null,
) : MobModelFeature<R>(mob, model, layers, babyHead) {
    protected val body = instance.transform["body"]
    protected val frontLeft = instance.transform["front_left"]
    protected val frontRight = instance.transform["front_right"]
    protected val hindLeft = instance.transform["hind_left"]
    protected val hindRight = instance.transform["hind_right"]

    override fun updatePose() {
        val swing = legSwing()
        body.pose()
        // diagonal legs move together
        frontLeft.pose(pitch = swing)
        frontRight.pose(pitch = -swing)
        hindLeft.pose(pitch = -swing)
        hindRight.pose(pitch = swing)
    }
}
