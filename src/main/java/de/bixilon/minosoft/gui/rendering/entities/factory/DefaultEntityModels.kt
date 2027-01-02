/*
 * Minosoft
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.entities.factory

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.minosoft.data.registries.factory.DefaultFactory
import de.bixilon.minosoft.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.item.ItemEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.item.PrimedTNTEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.feature.armor.VanillaArmorModels
import de.bixilon.minosoft.gui.rendering.entities.renderer.lightning.LightningBoltRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.display.BlockDisplayEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.display.ItemDisplayEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.display.TextDisplayEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.FallbackLivingEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.ChickenRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.CowRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.PigRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.SheepRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.WolfRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.CreeperRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.SkeletonRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.SpiderRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.ZombieRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.npc.VillagerRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.player.PlayerRenderer
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

object DefaultEntityModels : DefaultFactory<RegisteredEntityModelFactory<*>>(
    PlayerRenderer,
    PigRenderer, CowRenderer, CowRenderer.MooshroomFactory, SheepRenderer, WolfRenderer, ChickenRenderer,
    ZombieRenderer, CreeperRenderer, SpiderRenderer, SpiderRenderer.Cave,
    SkeletonRenderer, SkeletonRenderer.StrayFactory, SkeletonRenderer.WitherFactory,
    VillagerRenderer, VillagerRenderer.TraderFactory,
    PrimedTNTEntityRenderer, FallingBlockEntityRenderer, ItemEntityRenderer,
    LightningBoltRenderer,
    BlockDisplayEntityRenderer, ItemDisplayEntityRenderer, TextDisplayEntityRenderer,
) {

    fun load(loader: ModelLoader, latch: AbstractLatch?) {
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loading entity models..." }

        VanillaArmorModels.register(loader)
        FallbackLivingEntityRenderer.register(loader)
        for (type in loader.context.session.registries.entityType) {
            val factory = this[type.identifier] ?: continue
            factory.register(loader)
            type.modelFactory = factory
        }
    }
}
