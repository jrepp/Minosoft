/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import java.util.Collections

/** Immutable native presentation choices; every child keeps its own geometry, textures and transforms. */
class ModelItemViews(val base: ItemModel,views: Map<DisplayPositions,ItemModel>) {
    val views: Map<DisplayPositions,ItemModel> = Collections.unmodifiableMap(LinkedHashMap(views))
    init {
        require(views.size<=DisplayPositions.VALUES.size)
        var nodes=0;var faces=0L;var masks=0
        fun geometry(model: BlockModel,depth: Int) {
            require(depth<=32 && ++nodes<=512)
            faces+=model.elements.orEmpty().sumOf { it.faces.size }+model.quads.orEmpty().size
            faces+=model.parts?.groups?.sumOf { group -> group.sumOf { it.size } } ?: 0
            faces+=model.fragments?.parts?.values?.sumOf { it.size } ?: 0
            require(faces<=65_536)
            model.assembly?.children?.values?.forEach { geometry(it,depth+1) }
        }
        fun count(model: ItemModel,depth: Int) {
            require(depth<=32 && ++nodes<=512)
            masks+=model.spriteLayers?.layers?.size ?: 0;require(masks<=32)
            geometry(BlockModel(elements=model.elements,textures=null,quads=model.quads,parts=model.parts,fragments=model.fragments,assembly=model.assembly),depth)
            model.views?.let { count(it.base,depth+1);it.views.values.forEach { child -> count(child,depth+1) } }
        }
        count(base,1);views.values.forEach { count(it,1) }
    }
    companion object {
        const val FIELD="minosoft:item_views"
        private val depth=ThreadLocal.withInitial { 0 }
        fun read(raw: Any,resolve: (JsonObject)->ItemModel): ModelItemViews {
            require(raw is Map<*,*> && raw.keys==setOf("base","views"))
            val base=raw["base"];val views=raw["views"]
            require(base is Map<*,*> && views is Map<*,*> && views.size<=DisplayPositions.VALUES.size)
            val names=DisplayPositions.VALUES.associateBy { it.name.lowercase() }
            require(views.keys.all { it is String && it in names })
            val previous=depth.get();require(previous<32);depth.set(previous+1)
            try {
                return ModelItemViews(resolve(base.asJsonObject()),views.entries.associate { (name,value) ->
                    require(value is Map<*,*>);names.getValue(name as String) to resolve(value.asJsonObject())
                })
            } finally { if(previous==0) depth.remove() else depth.set(previous) }
        }
    }
}
