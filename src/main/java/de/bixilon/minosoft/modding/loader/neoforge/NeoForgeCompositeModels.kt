/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelAssembly
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelOrientation

/** Composite declarations become named native models; inline parents still use the complete consumer asset stack. */
object NeoForgeCompositeModels {
    val FORMAT=ResourceLocation.of("neoforge:composite")
    fun register(owner: String): AutoCloseable = BlockModelContributions.registerNormalizer(owner,FORMAT) { version,_,_,data ->
        NeoForgeRelease.requireSupported(version);normalize(data)
    }
    fun normalize(data: JsonObject): JsonObject {
        require(data["loader"]==FORMAT.toString())
        require(data.keys.all { it in setOf("loader","children","item_render_order","visibility","parent","textures","display","render_type","gui_light","ambientocclusion") })
        val children=data["children"];require(children is Map<*,*> && children.size in 1..64)
        require(children.all { (key,value) -> key is String && key.length in 1..128 && key.matches(Regex("[A-Za-z0-9_./-]+")) && value is Map<*,*> })
        val visibility=data["visibility"] ?: emptyMap<String,Boolean>()
        require(visibility is Map<*,*> && visibility.size<=64 && visibility.all { (name,visible) -> name in children && visible is Boolean })
        val visible=children.filterKeys { visibility[it]!=false }.mapValues { (_,raw) ->
            val child=(raw as Map<*,*>).asJsonObject()
            val transform=child["transform"]
            if(transform==null) child else {
                require(transform is Map<*,*> && transform.keys==setOf("origin","rotation") && transform["origin"]=="center") { "Unsupported composite child transform." }
                val native=mapOf("origin" to listOf(.5f,.5f,.5f),"degrees" to requireNotNull(transform["rotation"]))
                ModelOrientation.read(native)
                child.filterKeys { it!="transform" }+mapOf(ModelOrientation.FIELD to native)
            }
        }
        val order=data["item_render_order"] ?: children.keys.toList()
        require(order is List<*> && order.size<=256 && order.all { it is String && it in visible })
        return data.filterKeys { it !in setOf("loader","children","item_render_order","visibility") }+
            mapOf(ModelAssembly.FIELD to mapOf("children" to visible,"item_order" to order))
    }
}
