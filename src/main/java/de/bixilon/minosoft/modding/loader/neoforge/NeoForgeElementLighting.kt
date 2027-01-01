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
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelLighting

/** Original ExtraFaceData light and AO declarations end at this source boundary. */
object NeoForgeElementLighting {
    fun register(owner: String): AutoCloseable = BlockModelContributions.registerDocumentNormalizer(owner,ResourceLocation.of("minosoft:neoforge-element-lighting")) { version,_,_,data ->
        val elements = data["elements"] ?: return@registerDocumentNormalizer data
        require(elements is List<*> && elements.size <= 4096)
        var changed = false
        val converted = elements.map { raw ->
            require(raw is Map<*,*>)
            val value = raw.asJsonObject()
            if(value.containsKey("neoforge_data") || (value["faces"] as? Map<*,*>)?.values?.any { it is Map<*,*> && it.containsKey("neoforge_data") } == true) {
                require(version() == "1.20.4") { "Unsupported extra-face-data source version" }
                changed = true
                element(value)
            } else value
        }
        if(changed) data + ("elements" to converted) else data
    }
    fun element(raw: JsonObject): JsonObject {
        require(raw.size <= 32)
        val inherited = raw["neoforge_data"]?.let(::read)
        val faces = raw["faces"];require(faces is Map<*,*> && faces.size <= 6)
        val normalized = faces.entries.associate { (direction,value) ->
            require(direction is String && value is Map<*,*> && value.size <= 32)
            val face = value.asJsonObject()
            val lighting = face["neoforge_data"]?.let(::read) ?: inherited
            val result = if(lighting == null) face else {
                require(ModelLighting.FIELD !in face) { "Conflicting source and native lighting" }
                face.filterKeys { it != "neoforge_data" } + (ModelLighting.FIELD to lighting.json())
            }
            direction to result
        }
        return raw.filterKeys { it != "neoforge_data" } + ("faces" to normalized)
    }
    private fun read(raw: Any): ModelLighting {
        require(raw is Map<*,*> && raw.keys.all { it in setOf("block_light","sky_light","ambient_occlusion") }) { "Unsupported extra-face-data fields" }
        return ModelLighting.read(raw.entries.associate { (key,value) ->
            val native = when(key) { "block_light" -> "block";"sky_light" -> "sky";else -> "ambient_occlusion" }
            native to value
        })
    }
}
