/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.TintedItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ContainedCuboidItemRender
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Original shells and liquid contents; tier RGB follows the selected resource palette; gaseous opacity remains partial. */
object MekanismFluidTankModels {
    internal val TIERS = MekanismTierColors.defaults

    fun register(owner: String, capacity: ((PlaySession, String) -> Int?)? = null): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            for (tier in TIERS.keys) scope.own(ItemModelContributions.register(owner, ResourceLocation.of("mekanism:${tier}_fluid_tank")) { context, item ->
                // A resource pack's explicit replacement retains priority over the source renderer.
                if (!item.builtinEntity || item.hasGeometry) return@register null
                val color = MekanismTierColors.load(context.session.assets).getValue(tier)
                val shell = requireNotNull(context.models.block.loadBlock(ResourceLocation.of("mekanism:block/fluid_tank"))) {
                    "Pinned fluid tank shell model is missing."
                }
                val model = ItemModel(display = item.display, textures = shell.textures, elements = shell.elements,
                    guiLight = shell.guiLight, ambientOcclusion = shell.ambientOcclusion)
                val prototype = requireNotNull(model.load(context.textures))
                val sampler = capacity?.let { resolve -> MekanismFluidTankLiquids.prepare(context.textures) { resolve(context.session, tier) } }
                ItemModelContribution(prototype.decorated {
                    val tinted = TintedItemRender(it, RGBArray(intArrayOf(0xffffff, color)))
                    if (sampler == null) tinted else ContainedCuboidItemRender(tinted, sampler)
                }, complete = false)
            })
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
