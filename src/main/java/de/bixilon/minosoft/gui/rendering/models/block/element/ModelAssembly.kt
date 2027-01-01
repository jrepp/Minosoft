/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import java.util.Collections

/** Named native components keep their own texture namespaces and geometry state. */
class ModelAssembly(children: Map<String,BlockModel>, itemOrder: List<String>) {
    val children: Map<String,BlockModel> = Collections.unmodifiableMap(LinkedHashMap(children))
    val itemOrder: List<String> = Collections.unmodifiableList(ArrayList(itemOrder))
    init {
        require(children.size<=64 && children.keys.all { it.length in 1..128 && it.matches(Regex("[A-Za-z0-9_./-]+")) })
        require(itemOrder.size<=256 && itemOrder.all { it in children })
        var models=0;var faces=0
        fun count(model: BlockModel, depth: Int) {
            require(depth<=32 && ++models<=4096)
            for(element in model.elements.orEmpty()) {
                require(listOf(element.from.x,element.from.y,element.from.z,element.to.x,element.to.y,element.to.z).all { it.isFinite() && it in -16f..16f })
                element.rotation?.let { rotation ->
                    require(rotation.angle.isFinite() && listOf(rotation.origin.x,rotation.origin.y,rotation.origin.z).all { it.isFinite() && it in -16f..16f })
                }
            }
            faces+=model.elements.orEmpty().sumOf { it.faces.size }+model.quads.orEmpty().size
            faces+=model.fragments?.parts?.values?.sumOf { it.size } ?: 0
            faces+=model.parts?.groups?.sumOf { it.sumOf { it.size } } ?: 0
            require(faces<=65_536)
            model.assembly?.children?.values?.forEach { count(it,depth+1) }
        }
        children.values.forEach { count(it,1) }
        var itemFaces=0L;var itemNodes=0
        fun passes(model: BlockModel, depth: Int) {
            require(depth<=32 && ++itemNodes<=4096)
            val assembly=model.assembly
            if(assembly!=null) for(name in assembly.itemOrder) passes(assembly.children.getValue(name),depth+1)
            else {
                itemFaces+=model.elements.orEmpty().sumOf { it.faces.size }.toLong()+model.quads.orEmpty().size
                itemFaces+=model.parts?.defaultQuads()?.size ?: 0
                require(itemFaces<=65_536)
            }
        }
        itemOrder.forEach { passes(children.getValue(it),1) }
    }
    companion object {
        const val FIELD="minosoft:assembly"
        private val depth=ThreadLocal.withInitial { 0 }
        fun read(value: Any, resolve: (JsonObject)->BlockModel): ModelAssembly {
            require(value is Map<*,*> && value.keys==setOf("children","item_order"))
            val children=value["children"];val order=value["item_order"]
            require(children is Map<*,*> && children.size<=64 && order is List<*> && order.size<=256)
            require(children.keys.all { it is String } && order.all { it is String })
            val previous=depth.get();require(previous<32);depth.set(previous+1)
            try {
                val parsed=children.entries.associate { (name,raw) -> require(raw is Map<*,*>);name as String to resolve(raw.asJsonObject()) }
                return ModelAssembly(parsed,order.map { it as String })
            } finally { if(previous==0) depth.remove() else depth.set(previous) }
        }
    }
}
