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

import de.bixilon.minosoft.data.entities.entities.animal.Wolf
import de.bixilon.minosoft.data.registries.effects.attributes.MinecraftAttributes
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.model.animal.WolfModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModelLayer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.readMobModel
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.textured
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.tint.tints.item.BannerTint.cloth

class WolfRenderer(renderer: EntitiesRenderer, entity: Wolf) : AnimalRenderer<Wolf>(renderer, entity) {
    private var current = WILD

    var sitting = false
        private set
    var angry = false
        private set
    /** How far the tail is lifted, in radians. 0 is straight down */
    var tail = WolfModelFeature.WILD_TAIL
        private set
    var collarColor: RGBColor = ChatColors.WHITE.rgb()
        private set

    override fun getModel() = current
    override fun getLayers() = if (current == TAMED) COLLARS else emptyList()
    override fun layerTint(layer: MobModelLayer, light: RGBColor) = light * collarColor
    override fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>) = WolfModelFeature(this, model, layers)

    override fun updateState() {
        val tamed = entity.isTamed
        angry = entity.isAngry
        sitting = entity.isSitting
        tail = when {
            angry -> WolfModelFeature.ANGRY_TAIL
            tamed -> WolfModelFeature.tamedTail(entity.health, entity.attributes[MinecraftAttributes.MAX_HEALTH])
            else -> WolfModelFeature.WILD_TAIL
        }
        if (tamed) collarColor = entity.collarColor.cloth

        current = when {
            tamed -> TAMED
            angry -> ANGRY
            else -> WILD
        }
    }

    companion object : RegisteredEntityModelFactory<Wolf>, Identified {
        override val identifier get() = Wolf.identifier
        val WILD = minecraft("entities/wolf/wolf").sModel()
        val TAMED = minecraft("entities/wolf/wolf_tame").sModel()
        val ANGRY = minecraft("entities/wolf/wolf_angry").sModel()
        val COLLAR = minecraft("entities/wolf/wolf_collar").sModel()
        private val COLLARS = listOf(MobModelLayer(COLLAR))

        override fun create(renderer: EntitiesRenderer, entity: Wolf) = WolfRenderer(renderer, entity)

        override fun register(loader: ModelLoader) {
            loader.skeletal.register(WILD)

            val model = loader.readMobModel(WILD) ?: return
            loader.skeletal.register(TAMED, model.textured(minecraft("entity/wolf/wolf_tame")))
            loader.skeletal.register(ANGRY, model.textured(minecraft("entity/wolf/wolf_angry")))
            loader.skeletal.register(COLLAR, model.textured(minecraft("entity/wolf/wolf_collar")))
        }
    }
}
