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
import de.bixilon.minosoft.data.container.equipment.EquipmentSlots
import de.bixilon.minosoft.data.entities.entities.monster.AbstractSkeleton
import de.bixilon.minosoft.data.entities.entities.monster.Skeleton
import de.bixilon.minosoft.data.entities.entities.monster.Stray
import de.bixilon.minosoft.data.entities.entities.monster.WitherSkeleton
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.weapon.attack.range.pullable.BowItem
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.feature.armor.VanillaArmorPoseSource
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.mob.SkeletonModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModelLayer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.readMobModel
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.textured
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRenderer
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel

class SkeletonRenderer<E : AbstractSkeleton>(
    renderer: EntitiesRenderer,
    entity: E,
    private val modelName: ResourceLocation,
    private val layers: List<MobModelLayer> = emptyList(),
    override val modelScale: Vec3f = NORMAL_SCALE,
) : MobRenderer<E>(renderer, entity), VanillaArmorPoseSource {
    override val vanillaArmorPose get() = (model as? SkeletonModelFeature)?.instance
    var arms = ArmPose.HANGING
        private set

    override fun getModel() = modelName
    override fun getLayers() = layers
    override fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>) = SkeletonModelFeature(this, model, layers)

    override fun updateState() {
        arms = when {
            !entity.isAggressive -> ArmPose.HANGING
            entity.equipment[EquipmentSlots.MAIN_HAND]?.item is BowItem -> ArmPose.AIMING
            else -> ArmPose.REACHING
        }
    }

    enum class ArmPose {
        HANGING,
        REACHING,
        AIMING,
    }

    companion object : RegisteredEntityModelFactory<Skeleton>, Identified {
        override val identifier get() = Skeleton.identifier
        val SKELETON = minecraft("entities/skeleton/skeleton").sModel()

        override fun create(renderer: EntitiesRenderer, entity: Skeleton) = SkeletonRenderer(renderer, entity, SKELETON)
        override fun register(loader: ModelLoader) = loader.skeletal.register(SKELETON)

        private fun ModelLoader.registerVariant(name: ResourceLocation, texture: String) {
            val model = readMobModel(SKELETON) ?: return
            skeletal.register(name, model.textured(minecraft("entity/skeleton/$texture")))
        }
    }

    object StrayFactory : RegisteredEntityModelFactory<Stray>, Identified {
        override val identifier get() = Stray.identifier
        val STRAY = minecraft("entities/stray/stray").sModel()
        val CLOTHES = MobModelLayer(minecraft("entities/stray/overlay").sModel())
        private val LAYERS = listOf(CLOTHES)

        override fun create(renderer: EntitiesRenderer, entity: Stray) = SkeletonRenderer(renderer, entity, STRAY, LAYERS)

        override fun register(loader: ModelLoader) {
            loader.registerVariant(STRAY, "stray")
            loader.skeletal.register(CLOTHES.model)
        }
    }

    object WitherFactory : RegisteredEntityModelFactory<WitherSkeleton>, Identified {
        override val identifier get() = WitherSkeleton.identifier
        val WITHER_SKELETON = minecraft("entities/wither_skeleton/wither_skeleton").sModel()
        private val SCALE = Vec3f(1.2f)

        override fun create(renderer: EntitiesRenderer, entity: WitherSkeleton) = SkeletonRenderer(renderer, entity, WITHER_SKELETON, modelScale = SCALE)
        override fun register(loader: ModelLoader) = loader.registerVariant(WITHER_SKELETON, "wither_skeleton")
    }
}
