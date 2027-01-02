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

package de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.entities.entities.monster.Creeper
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.mob.QuadrupedModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import kotlin.math.sin

class CreeperRenderer(renderer: EntitiesRenderer, entity: Creeper) : MobRenderer<Creeper>(renderer, entity) {
    override val modelScale get() = scale(entity.swelling(info.partialTick))

    override fun getModel() = CREEPER
    override fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>) = QuadrupedModelFeature(this, model)

    companion object : RegisteredEntityModelFactory<Creeper>, Identified {
        override val identifier get() = Creeper.identifier
        val CREEPER = minecraft("entities/creeper/creeper").sModel()

        override fun create(renderer: EntitiesRenderer, entity: Creeper) = CreeperRenderer(renderer, entity)
        override fun register(loader: ModelLoader) = loader.skeletal.register(CREEPER)

        /** It trembles and gets bigger right before it explodes */
        fun scale(swelling: Float): Vec3f {
            if (swelling <= 0.0f) return NORMAL_SCALE
            val tremble = 1.0f + sin(swelling * 100.0f) * swelling * 0.01f
            var size = swelling.coerceAtMost(1.0f)
            size *= size
            size *= size
            val width = (1.0f + size * 0.4f) * tremble
            return Vec3f(width, (1.0f + size * 0.1f) / tremble, width)
        }
    }
}
