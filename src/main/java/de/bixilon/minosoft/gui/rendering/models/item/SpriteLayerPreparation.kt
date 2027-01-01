/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelOrientation
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import de.bixilon.minosoft.util.KUtil.toResourceLocation

/** Registers dependencies and alpha capture before upload; baking consumes immutable mask snapshots. */
object SpriteLayerPreparation {
    fun prepare(item: ItemModel, definition: ModelSpriteLayers, textures: TextureManager): ItemModelPrototype {
        val mapping=BlockModel(elements=emptyList(),textures=item.textures)
        fun texture(reference: String): Texture? = if(reference.startsWith('#')) mapping.getOrNullTexture(reference,textures)
            else textures.static.create(reference.toResourceLocation().texture())
        val layers=definition.layers.mapNotNull { layer ->
            val mask=texture(layer.mask);val material=texture(layer.texture)
            if(layer.optional && (mask==null || material==null)) null else Triple(layer,requireNotNull(mask).also { it.requestAlphaMask() },requireNotNull(material))
        }
        val particle=definition.particle?.let(::texture) ?: layers.firstOrNull()?.third
        val prototype=ItemModelPrototype(emptyArray(),particle,item.display)
        return prototype.decoratedBase { base ->
            var work=0L;var faceWork=0
            val baked=layers.map { (layer,mask,material) ->
                val alpha=requireNotNull(mask.alphaMask) { "Sprite alpha was not captured during texture loading." }
                work+=alpha.pixelWork;require(work<=2_097_152)
                val geometry=SpriteMaskGeometry.elements(alpha.width,alpha.height,alpha.pixels(),layer.depth)
                faceWork+=geometry.sumOf { it.faces.size };require(faceWork<=65_536)
                val model=BlockModel(display=item.display,elements=geometry,textures=null,
                    ambientOcclusion=false,orientation=if(definition.flip) ModelOrientation(listOf(.5f,.5f,.5f),listOf(0f,0f,180f)) else null)
                model.loadedTextures["#material"]=material
                val apply=SingleBlockStateApply(model)
                // Every referenced texture was registered above; this only binds already-uploaded material objects.
                apply.load(textures)
                SampledMaterialItemRender(requireNotNull(apply.bake()),{ layer.color },layer.unlit)
            }
            if(baked.isEmpty()) base else {
                val assembled=VariantPartsItemRender(base,baked.map { listOf(it) }) { IntArray(baked.size) }
                object : ItemRender by assembled {
                    override fun isFlat(stack: ItemStack) = false
                    override fun isSprite(stack: ItemStack) = true
                }
            }
        }
    }
}
