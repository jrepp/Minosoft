/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad

/** Exact pinned static OBJ frontend. Asset dependencies use the consumer's complete resource stack. */
object NeoForgeObjModels {
    val FORMAT=ResourceLocation.of("neoforge:obj")
    fun register(owner: String): AutoCloseable = BlockModelContributions.registerNormalizer(owner,FORMAT) { version,assets,_,data ->
        NeoForgeRelease.requireSupported(version)
        normalize(assets,data)
    }
    fun normalize(assets: AssetsManager,data: JsonObject): JsonObject {
        require(data["loader"]==FORMAT.toString())
        require(data.keys.all { it in setOf("loader","model","flip_v","automatic_culling","shade_quads","emissive_ambient","mtl_override",
            "display","textures","parent","render_type","gui_light","ambientocclusion","overrides") }) { "Unsupported static OBJ model fields." }
        fun flag(name: String,fallback: Boolean): Boolean = (data[name] ?: fallback).also { require(it is Boolean) } as Boolean
        fun id(value: Any?): ResourceLocation {
            require(value is String && value.length in 3..256 && value.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
            val id=ResourceLocation.of(value);require(id.path.split('/').none { it=="." || it==".." });return id
        }
        val model=id(data["model"])
        val textures=data["textures"]
        require(textures==null || (textures is Map<*,*> && textures.size<=256 && textures.all { (key,value) -> key is String && key.length in 1..128 && value is String && value.length in 1..256 }))
        val override=data["mtl_override"]?.let { require(it is String && it.length in 1..256);it }
        var materialCache: Map<String,String>?=null
        fun read(path: ResourceLocation,maximum: Int): ByteArray = assets[path].use {
            it.readNBytes(maximum+1).also { bytes -> require(bytes.size<=maximum) { "OBJ dependency exceeds its byte budget: $path" } }
        }
        fun library(name: String): Map<String,String> {
            if(override!=null) materialCache?.let { return it }
            val selected=override ?: name
            require(selected.length in 1..256 && !selected.startsWith('/') && selected.split('/').none { it==".." || it=="." })
            val directory=model.path.substringBeforeLast('/',"")
            val relative=if(directory.isEmpty()) selected else "$directory/$selected"
            val path=if(':' in selected) id(selected) else id("${model.namespace}:$relative")
            val result=linkedMapOf<String,String>();val declared=hashSetOf<String>();val mapped=hashSetOf<String>();var current: String?=null
            for(line in NeoForgeObjGeometry.lines(read(path,65_536),65_536,4096)) {
                val fields=line.split(Regex("\\s+"))
                when(fields[0]) {
                    "newmtl" -> {
                        require(fields.size>=2 && result.size<256)
                        current=fields.drop(1).joinToString(" ");require(current.length in 1..256 && declared.size<256 && declared.add(current))
                        result[current]="minecraft:missingno"
                    }
                    "map_Kd" -> { require(fields.size==2);val key=requireNotNull(current);require(mapped.add(key));result[key]=fields[1] }
                    else -> throw IllegalArgumentException("Unsupported OBJ material directive: ${fields[0]}")
                }
            }
            require(result.isNotEmpty());if(override!=null) materialCache=result.toMap()
            return result
        }
        // In the supported material grammar ambient color is zero, so emissive_ambient has no effect.
        flag("emissive_ambient",true)
        val quads=NeoForgeObjGeometry.parse(read(model,262_144),flag("flip_v",false),flag("automatic_culling",true),flag("shade_quads",true),::library,if(override==null) emptyMap() else library(override))
        return data.filterKeys { it !in setOf("loader","model","flip_v","automatic_culling","shade_quads","emissive_ambient","mtl_override") }+
            mapOf(ModelQuad.FIELD to quads.map { it.json() })
    }
}
