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
import de.bixilon.minosoft.gui.rendering.models.item.ModelItemViews
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions

/** The source loader's perspective names end at the common item-view graph. */
object NeoForgeItemViews {
    val FORMAT=ResourceLocation.of("neoforge:separate_transforms")
    fun register(owner: String,legacyNameResources: Set<ResourceLocation> = emptySet()): AutoCloseable {
        require(legacyNameResources.size<=64)
        val legacy=legacyNameResources.toSet()
        return BlockModelContributions.registerNormalizer(owner,FORMAT) { version,_,resource,data ->
            NeoForgeRelease.requireSupported(version);normalize(data,resource in legacy)
        }
    }
    fun normalize(data: JsonObject,legacyNames: Boolean=false): JsonObject {
        require(data["loader"]==FORMAT.toString())
        require(data.keys.all { it in setOf("loader","base","perspectives","parent","textures","display","gui_light","ambientocclusion","overrides") })
        val base=data["base"];val perspectives=data["perspectives"]
        require(base is Map<*,*> && perspectives is Map<*,*>)
        val positions=DisplayPositions.VALUES.filter { it!=DisplayPositions.WORLD }
        val names=positions.associateBy { it.names.firstOrNull() ?: it.name.lowercase() }
        val aliases=if(legacyNames) positions.associateBy { it.name.lowercase() } else emptyMap()
        require(perspectives.size<=names.size)
        val normalized=linkedMapOf<String,Any>()
        for((name,value) in perspectives) {
            require(name is String && value is Map<*,*>)
            val position=requireNotNull(names[name] ?: aliases[name]) { "Unsupported source item context: $name" }
            require(normalized.put(position.name.lowercase(),value)==null) { "Duplicate source item context alias." }
        }
        return data.filterKeys { it !in setOf("loader","base","perspectives") }+
            mapOf(ModelItemViews.FIELD to mapOf("base" to base,"views" to normalized))
    }
}
