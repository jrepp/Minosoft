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

package de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.entities.entities.AgeableMob
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.util.Backports.nextFloatPort
import kotlin.random.Random
import kotlin.random.asJavaRandom

abstract class AnimalRenderer<E : AgeableMob>(renderer: EntitiesRenderer, entity: E) : MobRenderer<E>(renderer, entity) {
    override val modelScale = if (renderer.profile.animal.randomScale) Vec3f(Random.asJavaRandom().nextFloatPort(0.9f, 1.1f)) else NORMAL_SCALE
}
