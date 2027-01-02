/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.SyncedRegistryDataHandlers
import java.nio.file.Path
import java.util.WeakHashMap
import java.util.zip.ZipFile

/** Prepared source assets and validated per-session registry aliases. Item source uses each skin's first texture. */
class MekanismRobitSkins private constructor(declarations: Map<ResourceLocation,Definition>) : AutoCloseable {
    data class Definition(val texture: ResourceLocation,val model: ResourceLocation) {
        val textureResource: ResourceLocation get()=ResourceLocation.of("${texture.namespace}:textures/entity/robit/${texture.path}.png")
    }
    val declarations: Map<ResourceLocation,Definition> = java.util.Map.copyOf(declarations)
    val variants: List<Definition> = java.util.List.copyOf(listOf(declarations.getValue(BASE)) + declarations.entries.sortedBy {it.key.toString()}.map {it.value}.distinct().filter {it!=declarations.getValue(BASE)})
    private val sessions=WeakHashMap<PlaySession,Map<ResourceLocation,Int>>()
    @Volatile private var closed=false
    fun register(owner: String)=SyncedRegistryDataHandlers.register(owner,REGISTRY) { session,raw ->
        NeoForgeRelease.requireSupported(session.version.name)
        val accepted=decode(raw)
        synchronized(sessions) {check(!closed);sessions[session]=accepted}
    }
    fun decode(raw: Any): Map<ResourceLocation,Int> {
        require(raw is Map<*,*> && raw.keys==setOf("type","value") && raw["type"]==REGISTRY.toString())
        val values=raw["value"];require(values is List<*> && values.size in 1..128)
        val result=linkedMapOf<ResourceLocation,Int>();val ids=hashSetOf<Int>()
        for(value in values) {
            require(value is Map<*,*> && value.keys==setOf("name","id","element"))
            val name=id(value["name"]);val number=value["id"];require(number is Int && number in 0..65535 && ids.add(number))
            val element=value["element"];require(element is Map<*,*> && element.size in 1..2 && element.keys.all {it in setOf("textures","customModel","custom_model")})
            val definition=definition(element)
            val index=variants.indexOf(definition)
            require(index>=0) {"Robit skin $name requires assets outside the prepared model generation"}
            require(result.put(name,index)==null) {"Duplicate Robit skin identity"}
        }
        require(BASE in result) {"Missing default Robit skin"}
        return java.util.Map.copyOf(result)
    }
    fun select(session: PlaySession,nbt: Map<String,Any>): Int {
        val name=try {readStack(nbt)} catch (_: IllegalArgumentException) {BASE}
        return synchronized(sessions) {val registry=sessions[session];registry?.get(name) ?: registry?.get(BASE) ?: 0}
    }
    override fun close() {synchronized(sessions){closed=true;sessions.clear()}}
    companion object {
        val REGISTRY=ResourceLocation.of("mekanism:robit_skin")
        val BASE=ResourceLocation.of("mekanism:robit")
        val MODEL=ResourceLocation.of("mekanism:item/robit")
        fun id(raw: Any?): ResourceLocation {
            require(raw is String && raw.length in 3..256 && raw.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
            require(raw.substringAfter(':').split('/').none {it=="." || it==".."})
            return ResourceLocation.of(raw)
        }
        private fun definition(raw: Map<*,*>): Definition {
            val textures=raw["textures"];require(textures is List<*> && textures.size in 1..64)
            val ids=textures.map(::id)
            return Definition(ids.first(),(raw["customModel"] ?: raw["custom_model"])?.let(::id) ?: MODEL)
        }
        fun readStack(nbt: Map<String,Any>): ResourceLocation {
            val raw=nbt["neoforge:attachments"] ?: return BASE
            require(raw is Map<*,*> && raw.size<=64)
            return raw["mekanism:robit_skin"]?.let(::id) ?: BASE
        }
        fun prepare(path: Path): MekanismRobitSkins {
            val result=linkedMapOf<ResourceLocation,Definition>();val prefix="data/mekanism/mekanism/robit_skin/"
            ZipFile(path.toFile()).use { zip ->
                val entries=zip.entries()
                while(entries.hasMoreElements()) {
                    val entry=entries.nextElement();val name=entry.name
                    if(!name.startsWith(prefix) || !name.endsWith(".json"))continue
                    require(result.size<64 && entry.size in 1..65536)
                    val key=id("mekanism:"+name.removePrefix(prefix).removeSuffix(".json"))
                    val raw=zip.getInputStream(entry).use { stream -> val bytes=stream.readNBytes(65537);require(bytes.size<=65536);ModelData.read(bytes.inputStream()) }
                    require(raw.keys.all {it in setOf("type","textures","customModel","custom_model","advancement")})
                    require(raw["type"] in setOf("mekanism:basic","mekanism:advancement_based"))
                    require(result.put(key,definition(raw))==null)
                }
            }
            require(BASE in result && result.size in 1..64)
            return MekanismRobitSkins(result)
        }
    }
}
