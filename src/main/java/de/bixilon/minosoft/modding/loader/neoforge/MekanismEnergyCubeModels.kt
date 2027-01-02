/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.VariantPartsItemRender
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.gui.rendering.models.item.AnimatedPartsItemRender
import de.bixilon.minosoft.gui.rendering.models.item.SampledMaterialItemRender
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.RenderAnimationClock
import java.math.BigInteger

/** Original geometry, saved port variants and charge-scaled procedural core. Tier RGB follows the selected resource palette. */
object MekanismEnergyCubeModels {
    fun register(owner: String, capacity: ((PlaySession,String)->BigInteger?)? = null): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            for (tier in listOf("basic", "advanced", "elite", "ultimate", "creative")) {
                scope.own(ItemModelContributions.register(owner, ResourceLocation.of("mekanism:${tier}_energy_cube")) { context, item ->
                    if (!item.builtinEntity || item.hasGeometry) return@register null
                    val shell = requireNotNull(context.models.block.loadBlock(ResourceLocation.of("mekanism:block/energy_cube/$tier")))
                    val geometry = MekanismEnergyCubeGeometry.load(context)
                    fun prepare(elements: List<ModelElement>) = requireNotNull(ItemModel(
                        display = item.display, textures = shell.textures, elements = elements,
                        guiLight = shell.guiLight, ambientOcclusion = shell.ambientOcclusion,
                    ).load(context.textures))
                    val frame = prepare(geometry.frame)
                    val variants = geometry.variants.map { group -> group.map(::prepare) }
                    val tierColor = MekanismTierColors.load(context.session.assets).getValue(tier)
                    val coreTexture = capacity?.let { context.textures.static.create(MekanismEnergyCore.texture,mipmaps = false) }
                    ItemModelContribution(frame.decorated { base ->
                        val shellRender = VariantPartsItemRender(base, variants.map { group -> group.map { it.bake() } }) { stack ->
                            try { MekanismEnergyCubeSides.read(Mekanism21.itemData(stack), tier == "creative") }
                            catch (_: IllegalArgumentException) { IntArray(6) }
                        }
                        if (coreTexture == null) shellRender else {
                            val core = MekanismGearModels.bake(MekanismEnergyCore.faces.map { MekanismJavaBox.Face(it.positions,it.uv) },coreTexture,item)
                            val material = SampledMaterialItemRender(core,{ stack ->
                                capacity(context.session,tier)?.let { limit ->
                                    try { MekanismEnergyCore.color(tierColor,MekanismEnergyCubeContents.scale(Mekanism21.itemData(stack),limit)) }
                                    catch (_: IllegalArgumentException) { null }
                                }
                            },fullBright = true)
                            AnimatedPartsItemRender(shellRender,listOf(material),poses = { listOf(MekanismEnergyCore.pose(RenderAnimationClock.ticks())) },
                                revision = { (RenderAnimationClock.ticks()*4).toLong() },animated = { stack ->
                                    try { MekanismEnergyCubeContents.stored(Mekanism21.itemData(stack)).signum() > 0 }
                                    catch (_: IllegalArgumentException) { false }
                                })
                        }
                    }, complete = false)
                })
            }
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
