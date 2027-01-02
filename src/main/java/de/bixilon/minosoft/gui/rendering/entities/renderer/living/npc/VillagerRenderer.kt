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

package de.bixilon.minosoft.gui.rendering.entities.renderer.living.npc

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.entities.entities.npc.villager.AbstractVillager
import de.bixilon.minosoft.data.entities.entities.npc.villager.Villager
import de.bixilon.minosoft.data.entities.entities.npc.villager.WanderingTrader
import de.bixilon.minosoft.data.entities.entities.npc.villager.data.VillagerData
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.mob.VillagerModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModelLayer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.readMobModel
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.textured
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel

class VillagerRenderer<E : AbstractVillager>(
    renderer: EntitiesRenderer,
    entity: E,
    private val modelName: ResourceLocation,
) : MobRenderer<E>(renderer, entity) {
    private var data: VillagerData? = null
    private var baby = false
    private var layers: List<MobModelLayer> = emptyList()
    override val modelScale get() = if (isBaby) BABY_SCALE else SCALE

    override fun getModel() = modelName
    override fun getLayers() = layers
    override fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>) = VillagerModelFeature(this, model, layers)

    override fun updateState() {
        val data = (entity as? Villager)?.villagerData ?: return
        val baby = isBaby
        if (data == this.data && baby == this.baby) return
        this.data = data
        this.baby = baby
        val skeletal = renderer.context.models.skeletal
        layers = VillagerClothes.layers(data, baby) { skeletal[it] != null }
    }

    companion object : RegisteredEntityModelFactory<Villager>, Identified {
        override val identifier get() = Villager.identifier
        val VILLAGER = minecraft("entities/villager/villager").sModel()
        private val SCALE = Vec3f(0.9375f)
        private val BABY_SCALE = SCALE * 0.5f

        override fun create(renderer: EntitiesRenderer, entity: Villager) = VillagerRenderer(renderer, entity, VILLAGER)

        override fun register(loader: ModelLoader) {
            loader.skeletal.register(VILLAGER)
            VillagerClothes.register(loader, loader.readMobModel(VILLAGER) ?: return)
        }
    }

    object TraderFactory : RegisteredEntityModelFactory<WanderingTrader>, Identified {
        override val identifier get() = WanderingTrader.identifier
        val TRADER = minecraft("entities/wandering_trader/wandering_trader").sModel()

        override fun create(renderer: EntitiesRenderer, entity: WanderingTrader) = VillagerRenderer(renderer, entity, TRADER)

        override fun register(loader: ModelLoader) {
            val model = loader.readMobModel(VILLAGER) ?: return
            loader.skeletal.register(TRADER, model.textured(minecraft("entity/wandering_trader")))
        }
    }
}
