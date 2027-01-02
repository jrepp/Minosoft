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

import de.bixilon.minosoft.assets.util.InputStreamUtil.readJson
import de.bixilon.minosoft.data.entities.entities.animal.Wolf
import de.bixilon.minosoft.data.registries.effects.attributes.MinecraftAttributes
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.CemLimbSample
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.CemLimbState
import de.bixilon.minosoft.gui.rendering.entities.model.animal.AnimalModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.animal.WolfModelFeature
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.model.SkeletalModel
import de.bixilon.minosoft.gui.rendering.tint.tints.item.BannerTint.cloth
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class WolfRenderer(renderer: EntitiesRenderer, entity: Wolf) : AnimalRenderer<Wolf>(renderer, entity) {
    private val limbs = CemLimbState()
    private var age = Int.MIN_VALUE
    private var current = WILD

    var limb = CemLimbSample.ZERO
        private set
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

    /** The state of a wolf only changes with a tick, there is no need to look it up every frame */
    private fun updateState() {
        if (entity.age == age) return
        age = entity.age

        val tamed = entity.isTamed
        angry = entity.isAngry
        sitting = entity.isSitting
        tail = when {
            angry -> WolfModelFeature.ANGRY_TAIL
            tamed -> WolfModelFeature.tamedTail(entity.health, entity.attributes[MinecraftAttributes.MAX_HEALTH])
            else -> WolfModelFeature.WILD_TAIL
        }
        if (tamed) collarColor = entity.collarColor.cloth

        val next = when {
            tamed -> TAMED
            angry -> ANGRY
            else -> WILD
        }
        if (next == current) return
        current = next
        if (model != null) unloadModel = true
    }

    override fun updateRenderInfo(time: ValueTimeMark) {
        super.updateRenderInfo(time)
        limb = limbs.sample(entity.age, entity.physics.position, info.partialTick, entity.attachment.vehicle == null, entity.isBaby)
    }

    override fun update(time: ValueTimeMark, delta: Duration, auxiliaryVisible: Boolean) {
        updateState()
        super.update(time, delta, auxiliaryVisible)
    }

    override fun createFeature(model: BakedSkeletalModel): AnimalModelFeature<AnimalRenderer<Wolf>> {
        if (model.contentIdentity != null) return super.createFeature(model) // brings its own animations
        val collar = if (current == TAMED) renderer.context.models.skeletal[COLLAR] else null
        return WolfModelFeature(this, model, collar)
    }

    companion object : RegisteredEntityModelFactory<Wolf>, Identified {
        override val identifier get() = Wolf.identifier
        private val MATERIAL = minecraft("entity/wolf/wolf")
        val WILD = minecraft("entities/wolf/wolf").sModel()
        val TAMED = minecraft("entities/wolf/wolf_tame").sModel()
        val ANGRY = minecraft("entities/wolf/wolf_angry").sModel()
        val COLLAR = minecraft("entities/wolf/wolf_collar").sModel()

        override fun create(renderer: EntitiesRenderer, entity: Wolf) = WolfRenderer(renderer, entity)

        override fun register(loader: ModelLoader) {
            loader.skeletal.register(WILD)

            val model: SkeletalModel = loader.context.session.assets.getOrNull(WILD)?.readJson() ?: return
            loader.skeletal.register(TAMED, model.textured(minecraft("entity/wolf/wolf_tame")))
            loader.skeletal.register(ANGRY, model.textured(minecraft("entity/wolf/wolf_angry")))
            loader.skeletal.register(COLLAR, model.textured(minecraft("entity/wolf/wolf_collar")))
        }

        private fun SkeletalModel.textured(texture: ResourceLocation): SkeletalModel {
            val material = textures.getValue(MATERIAL)
            return copy(textures = mapOf(MATERIAL to material.copy(source = texture.texture())))
        }
    }
}
