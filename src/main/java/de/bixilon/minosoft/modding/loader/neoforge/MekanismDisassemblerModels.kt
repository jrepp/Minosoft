/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.item.AlphaLayersItemRender
import de.bixilon.minosoft.gui.rendering.models.item.AnimatedPartsItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.ItemPartBlend

/** Original rigid source assembly and BLADE source-one blend, without linking original Java. */
object MekanismDisassemblerModels {
    fun register(owner: String): AutoCloseable {
        val grouped=MekanismDisassemblerParts.boxes.partition { it.name in MekanismDisassemblerParts.bladeNames }
        val blade=grouped.first.flatMap { it.faces(Vec2f(64f,32f),false) }
        val body=grouped.second.flatMap { it.faces(Vec2f(64f,32f),false) }
        return ItemModelContributions.register(owner,ResourceLocation.of("mekanism:atomic_disassembler")) { context,item ->
            if(!item.builtinEntity || item.hasGeometry) return@register null
            val texture=context.textures.static.create(ResourceLocation.of("mekanism:render/atomic_disassembler.png"))
            val prototype=requireNotNull(ItemModel(display=item.display,textures=null,elements=emptyList()).load(context.textures))
            ItemModelContribution(prototype.decorated {
                val translucent=AlphaLayersItemRender(MekanismGearModels.bake(emptyList(),texture,item),listOf(
                    AlphaLayersItemRender.Layer(MekanismGearModels.bake(blade,texture,item),.75f)))
                AnimatedPartsItemRender(MekanismGearModels.bake(body,texture,item),listOf(translucent),
                    poses={ listOf(Mat4f()) },revision={ 0L },blends=listOf(ItemPartBlend.PREMULTIPLIED))
            },complete=false)
        }
    }
}
