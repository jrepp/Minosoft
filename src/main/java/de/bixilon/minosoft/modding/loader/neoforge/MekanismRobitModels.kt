/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.SelectedItemRender
import de.bixilon.minosoft.modding.api.ModRegistrationScope

/** Source custom loader ends at native elements, material bindings and prepared item alternatives. */
object MekanismRobitModels {
    val FORMAT=ResourceLocation.of("mekanism:robit")
    val CONTRIBUTION=ResourceLocation.of("minosoft:robit-item-variants")
    val BASE_TEXTURE="mekanism:entity/robit/robit"
    fun register(owner: String,skins: MekanismRobitSkins): AutoCloseable {
        val scope=ModRegistrationScope()
        try {
            scope.own(BlockModelContributions.registerNormalizer(owner,FORMAT) { version,_,_,data ->NeoForgeRelease.requireSupported(version);normalize(data)})
            scope.own(ItemModelContributions.register(owner,CONTRIBUTION) { context,item ->
                // Explicit resource bindings retain priority, matching the original missing-texture-only replacement.
                if(item.contribution!=CONTRIBUTION || item.textures?.get("robit")!=ResourceLocation.of("mekanism:textures/entity/robit/robit.png"))return@register null
                val prototypes=skins.variants.map { definition ->
                    val geometry=if(definition.model==MekanismRobitSkins.MODEL)item else requireNotNull(context.models.item.loadItem(definition.model))
                    val selected=ItemModel(display=geometry.display,textures=geometry.textures.orEmpty()+mapOf("robit" to definition.textureResource),
                        overrides=geometry.overrides,elements=geometry.elements,spriteLayers=geometry.spriteLayers,views=geometry.views,guiLight=geometry.guiLight,ambientOcclusion=geometry.ambientOcclusion,quads=geometry.quads,parts=geometry.parts,fragments=geometry.fragments,assembly=geometry.assembly,orientation=geometry.orientation)
                    requireNotNull(context.models.item.prepare(selected))
                }
                ItemModelContribution(prototypes.first().decorated { base ->
                    SelectedItemRender(prototypes.mapIndexed {index,prototype ->if(index==0)base else prototype.bake()}) {stack ->skins.select(context.session,Mekanism21.itemData(stack))}
                },complete=true)
            })
            return scope
        } catch(failure: Throwable){try{scope.close()}catch(cleanup:Throwable){failure.addSuppressed(cleanup)};throw failure}
    }
    fun normalize(data: JsonObject): JsonObject {
        require(data["loader"]==FORMAT.toString())
        require(data.size<=32 && data.keys.all {it in setOf("loader","credit","elements","parent","textures","display","gui_light","ambientocclusion","overrides")})
        val elements=data["elements"];require(elements is List<*> && elements.size in 1..4096)
        val textures=data["textures"];require(textures==null || textures is Map<*,*> && textures.size<=256)
        val bindings=textures?.entries?.associate { (key,value) ->
            require(key is String && key.length in 1..128 && value is String && value.length in 1..256)
            key to value
        }.orEmpty()
        return data.filterKeys {it!="loader"}+mapOf("textures" to (mapOf("robit" to BASE_TEXTURE)+bindings),"minosoft:contribution" to CONTRIBUTION.toString())
    }
}
