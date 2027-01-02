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
import de.bixilon.minosoft.data.entities.entities.monster.CaveSpider
import de.bixilon.minosoft.data.entities.entities.monster.Spider
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.mob.SpiderModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModelLayer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.readMobModel
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.textured
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel

class SpiderRenderer<E : Spider>(renderer: EntitiesRenderer, entity: E) : MobRenderer<E>(renderer, entity) {
    private val cave = entity is CaveSpider
    override val modelScale get() = if (cave) CAVE_SCALE else NORMAL_SCALE

    override fun getModel() = if (cave) CAVE_SPIDER else SPIDER
    override fun getLayers() = EYES
    override fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>) = SpiderModelFeature(this, model, layers)

    companion object : RegisteredEntityModelFactory<Spider>, Identified {
        override val identifier get() = Spider.identifier
        val SPIDER = minecraft("entities/spider/spider").sModel()
        val CAVE_SPIDER = minecraft("entities/cave_spider/cave_spider").sModel()
        private val EYES = listOf(MobModelLayer(minecraft("entities/spider/eyes").sModel(), glowing = true))
        private val CAVE_SCALE = Vec3f(0.7f)

        override fun create(renderer: EntitiesRenderer, entity: Spider) = SpiderRenderer(renderer, entity)

        override fun register(loader: ModelLoader) {
            loader.skeletal.register(SPIDER)
            val model = loader.readMobModel(SPIDER) ?: return
            for (layer in EYES) loader.skeletal.register(layer.model, model.textured(minecraft("entity/spider_eyes")))
        }
    }

    object Cave : RegisteredEntityModelFactory<CaveSpider>, Identified {
        override val identifier get() = CaveSpider.identifier

        override fun create(renderer: EntitiesRenderer, entity: CaveSpider) = SpiderRenderer(renderer, entity)

        override fun register(loader: ModelLoader) {
            val model = loader.readMobModel(SPIDER) ?: return
            loader.skeletal.register(CAVE_SPIDER, model.textured(minecraft("entity/spider/cave_spider")))
        }
    }
}
