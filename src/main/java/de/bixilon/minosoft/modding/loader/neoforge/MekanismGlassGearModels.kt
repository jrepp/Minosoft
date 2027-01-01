/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.item.AlphaLayersItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.modding.api.ModRegistrationScope

/** Source STANDARD glass materials projected together with their opaque bodies. */
object MekanismGlassGearModels {
    internal data class Definition(val texture: String, val boxes: List<MekanismJavaBox>, val opacity: Float)
    private val armoredNames = MekanismGlassGearParts.armoredJetpack.map { it.name }.toSet()
    internal val definitions = mapOf(
        "scuba_mask" to Definition("scuba_set",MekanismGlassGearParts.scubaMask,.3f),
        "jetpack" to Definition("jetpack",MekanismGlassGearParts.jetpack,.2f),
        "jetpack_armored" to Definition("jetpack",MekanismGlassGearParts.jetpack.filter { it.name !in armoredNames } + MekanismGlassGearParts.armoredJetpack,.2f),
    )

    fun register(owner: String): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            for ((name,definition) in definitions) {
                require(definition.boxes.size in 1..128)
                val groups = definition.boxes.partition { it.name.startsWith("glass") || it.name.startsWith("wingBlade") }
                val glass = groups.first.flatMap { it.faces(Vec2f(128f,64f),false) }
                val opaque = groups.second.flatMap { it.faces(Vec2f(128f,64f),false) }
                scope.own(ItemModelContributions.register(owner,ResourceLocation.of("mekanism:$name")) { context,item ->
                    if (!item.builtinEntity || item.hasGeometry) return@register null
                    val texture = context.textures.static.create(ResourceLocation.of("mekanism:render/${definition.texture}.png"))
                    val prototype = requireNotNull(ItemModel(display=item.display,textures=null,elements=emptyList()).load(context.textures))
                    ItemModelContribution(prototype.decorated {
                        AlphaLayersItemRender(MekanismGearModels.bake(opaque,texture,item),listOf(
                            AlphaLayersItemRender.Layer(MekanismGearModels.bake(glass,texture,item),definition.opacity)))
                    },complete=false)
                })
            }
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
