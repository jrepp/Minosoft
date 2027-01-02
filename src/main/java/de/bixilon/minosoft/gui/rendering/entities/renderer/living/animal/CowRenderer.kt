/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import de.bixilon.minosoft.data.entities.entities.animal.Cow
import de.bixilon.minosoft.data.entities.entities.animal.Mooshroom
import de.bixilon.minosoft.data.entities.entities.animal.Mooshroom.MooshroomVariants
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.mob.QuadrupedModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.readMobModel
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.textured
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel

class CowRenderer<E : Cow>(renderer: EntitiesRenderer, entity: E) : AnimalRenderer<E>(renderer, entity) {
    override fun getModel() = when ((entity as? Mooshroom)?.variant) {
        null -> COW
        MooshroomVariants.RED -> MooshroomFactory.RED
        MooshroomVariants.BROWN -> MooshroomFactory.BROWN
    }

    override fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>) = QuadrupedModelFeature(this, model, babyHead = BABY_HEAD)

    companion object : RegisteredEntityModelFactory<Cow>, Identified {
        override val identifier get() = Cow.identifier
        val COW = minecraft("entities/cow/cow").sModel()
        private val BABY_HEAD = Vec3f(0.0f, -10.0f, -4.0f)

        override fun create(renderer: EntitiesRenderer, entity: Cow) = CowRenderer(renderer, entity)

        override fun register(loader: ModelLoader) {
            loader.skeletal.register(COW)
        }
    }

    // TODO: the mushrooms on its back
    object MooshroomFactory : RegisteredEntityModelFactory<Mooshroom>, Identified {
        override val identifier get() = Mooshroom.identifier
        val RED = minecraft("entities/mooshroom/mooshroom").sModel()
        val BROWN = minecraft("entities/mooshroom/brown").sModel()

        override fun create(renderer: EntitiesRenderer, entity: Mooshroom) = CowRenderer(renderer, entity)

        override fun register(loader: ModelLoader) {
            val model = loader.readMobModel(COW) ?: return
            loader.skeletal.register(RED, model.textured(minecraft("entity/cow/red_mooshroom")))
            loader.skeletal.register(BROWN, model.textured(minecraft("entity/cow/brown_mooshroom")))
        }
    }
}
