/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.gui.rendering.models.block.state.TintedBlockModel
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities

/** Retains authored shell geometry, supplies native tier colors and prepares world-fluid materials before texture upload. */
object MekanismFluidTankWorldModels {
    internal val materials = java.util.Map.copyOf(MekanismFluidTankLiquids.materials +
        ("mekanism:steam" to MekanismFluidTankLiquids.Material("mekanism:liquid/steam", 0xffffff)))
    fun register(owner: String): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            for (tier in MekanismFluidTankModels.TIERS.keys) {
                val id = ResourceLocation.of("mekanism:${tier}_fluid_tank")
                scope.own(ContentBlockEntities.register(owner,id) { session,position,state -> MekanismFluidTankBlockEntity(session,position,state) })
                scope.own(BlockModelContributions.register(owner,id) { context,_,original ->
                    for (material in materials.values) {
                        context.textures.static.create(ResourceLocation.of(material.texture).texture())
                        context.textures.static.create(ResourceLocation.of(material.texture.removeSuffix("_still") + "_flow").texture())
                    }
                    val color = MekanismTierColors.load(context.session.assets).getValue(tier)
                    TintedBlockModel(original, RGBArray(intArrayOf(0xffffff, color)))
                })
            }
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
