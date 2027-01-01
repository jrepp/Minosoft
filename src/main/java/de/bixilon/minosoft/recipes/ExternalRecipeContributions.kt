/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.util.Collections
import java.util.WeakHashMap
import java.lang.ref.WeakReference

/** Owned, session-specific recipe descriptions supplement ordinary synchronized records. */
class RecipeContributionRegistry(private val publication: ContributionPublication = ContributionPublication.shared) {
    private val callbacks=PublishedCallbacks<String,(PlaySession)->Map<ResourceLocation,Recipe>>("recipe-contributions",String::class.java,32,publication)
    fun register(owner: String,provider: (PlaySession)->Map<ResourceLocation,Recipe>): AutoCloseable {
        require(owner.isNotBlank() && owner.length<=256)
        return callbacks.register(owner,provider)
    }
    private class Cache(val maps: List<Map<ResourceLocation,Recipe>>,val recipes: Map<ResourceLocation,Recipe>)
    private val cache=Collections.synchronizedMap(WeakHashMap<PlaySession,WeakReference<Cache>>())
    fun snapshot(session: PlaySession): Map<ResourceLocation,Recipe> {
        val maps=callbacks.snapshot(publication.view()).mapNotNull {callback -> callback.invoke {it(session)}}
        synchronized(cache){cache[session]?.get()?.let {old ->if(old.maps.size==maps.size && maps.indices.all {old.maps[it]===maps[it]})return old.recipes}}
        val result=LinkedHashMap<ResourceLocation,Recipe>();var budget=0
        for(map in maps){require(map.size<=65536-result.size);for((id,recipe) in map){budget+=RecipeTreeBudget.count(recipe,65536-budget);require(result.putIfAbsent(id,recipe)==null){"Conflicting recipe contribution: $id"}}}
        val snapshot=Collections.unmodifiableMap(result);synchronized(cache){cache[session]=WeakReference(Cache(maps,snapshot))};return snapshot
    }
    fun owners(view: ContributionPublication.View=publication.view()): List<String> = callbacks.keys(view)
    fun merge(session: PlaySession,base: Map<ResourceLocation,Recipe>,view: ContributionPublication.View=publication.view()): Map<ResourceLocation,Recipe> {
        require(base.size<=65536)
        val result=LinkedHashMap<ResourceLocation,Recipe>();var descriptions=0
        fun add(entries: Map<ResourceLocation,Recipe>) {
            require(entries.size<=65536-result.size) { "Too many contributed recipes" }
            for((id,recipe) in entries){descriptions+=RecipeTreeBudget.count(recipe,65536-descriptions);require(result.putIfAbsent(id,recipe)==null){"Conflicting recipe contribution: $id"}}
        }
        add(base)
        for(callback in callbacks.snapshot(view))callback.invoke {add(it(session))}
        return Collections.unmodifiableMap(result)
    }
}
object ExternalRecipeContributions {
    val registry=RecipeContributionRegistry()
}
