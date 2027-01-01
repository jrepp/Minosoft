/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.recipes

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.data.registries.registries.registry.AbstractRegistry
import de.bixilon.minosoft.protocol.versions.Version
import de.bixilon.minosoft.util.KUtil.toResourceLocation
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap

class RecipeRegistry(
    override var parent: AbstractRegistry<Recipe>? = null,
) : AbstractRegistry<Recipe> {
    // Unknown until the server initializes the player's recipe book.
    @Volatile private var unlocked: Set<ResourceLocation>? = null

    fun isUnlocked(id: ResourceLocation): Boolean? = unlocked?.contains(id)

    @Synchronized
    internal fun updateBook(ids: Collection<ResourceLocation>, initialize: Boolean = false, remove: Boolean = false) {
        val previous = unlocked
        unlocked = when {
            initialize -> ids.toSet()
            previous == null -> return
            remove -> previous - ids.toSet()
            else -> previous + ids
        }
    }

    private val idValueMap: Int2ObjectOpenHashMap<Recipe> = Int2ObjectOpenHashMap()
    private val valueIdMap: Object2IntOpenHashMap<Recipe> = Object2IntOpenHashMap<Recipe>().apply { defaultReturnValue(-1) }
    private val identifierRecipeMap: MutableMap<ResourceLocation, Recipe> = mutableMapOf()
    private val recipeIdentifierMap: MutableMap<Recipe, ResourceLocation> = mutableMapOf()

    @Volatile private var contributions: (() -> Map<ResourceLocation,Recipe>)? = null
    private var cachedSource: Map<ResourceLocation,Recipe>? = null
    private var cachedUniqueSize=0
    private var cachedNamed: Map<ResourceLocation,Recipe>? = null
    internal fun candidate(entries: Map<ResourceLocation,Recipe>): Map<ResourceLocation,Recipe> = LinkedHashMap(identifierRecipeMap).apply {putAll(entries)}
    internal fun bindContributions(source: () -> Map<ResourceLocation,Recipe>) {contributions=source;cachedNamed=null}
    private fun named(): Map<ResourceLocation,Recipe> {
        val extra=contributions?.invoke() ?: return identifierRecipeMap
        if(extra.isEmpty())return identifierRecipeMap
        if(cachedSource===extra)cachedNamed?.let {return it}
        require(extra.size<=65536-identifierRecipeMap.size)
        val candidate=LinkedHashMap(identifierRecipeMap)
        for((id,recipe) in extra)require(candidate.putIfAbsent(id,recipe)==null){"Conflicting recipe contribution: $id"}
        cachedUniqueSize=candidate.values.toSet().size;cachedSource=extra;cachedNamed=java.util.Collections.unmodifiableMap(candidate);return requireNotNull(cachedNamed)
    }
    /** Exact local name associations, including aliases whose recipe descriptions compare equal. */
    fun namedSnapshot(): Map<ResourceLocation,Recipe> = java.util.Collections.unmodifiableMap(LinkedHashMap(named()))

    override val size: Int
        get() = (parent?.size ?: 0) + maxOf(idValueMap.size, if(named()===identifierRecipeMap)recipeIdentifierMap.size else cachedUniqueSize)

    override fun get(any: Any?): Recipe? {
        return when (any) {
            null -> null
            is Number -> getOrNull(any.toInt())
            is ResourceLocation -> named()[any]
            is String -> get(any.toResourceLocation())
            is Identified -> get(any.identifier)
            else -> throw IllegalArgumentException("Can not get recipe from $any")
        } ?: parent?.get(any)
    }

    override fun getOrNull(id: Int): Recipe? {
        return idValueMap[id] ?: parent?.getOrNull(id)
    }

    override fun add(identifier: ResourceLocation, id: Int?, data: JsonObject, version: Version, registries: Registries?): Recipe? {
        TODO("Not yet implemented")
    }

    override fun getId(value: Recipe): Int {
        val id = valueIdMap.getInt(value)
        if (id >= 0) return id
        return parent?.getId(value) ?: throw IllegalArgumentException("No id available for $value")
    }

    override fun noParentIterator(): Iterator<Recipe> {
        return named().values.iterator() // ToDo
    }

    override fun clear() {
        unlocked = null
        contributions=null
        cachedNamed=null;cachedSource=null
        idValueMap.clear()
        valueIdMap.clear()
        identifierRecipeMap.clear()
        recipeIdentifierMap.clear()
    }

    fun getResourceLocation(recipe: Recipe): ResourceLocation? {
        return recipeIdentifierMap[recipe] ?: named().entries.firstOrNull {it.value===recipe}?.key
    }

    fun add(id: Int?, identifier: ResourceLocation?, recipe: Recipe) {
        cachedNamed=null;cachedSource=null
        if (id != null) {
            idValueMap[id] = recipe
            valueIdMap[recipe] = id
        }
        if (identifier != null) {
            identifierRecipeMap[identifier] = recipe
            recipeIdentifierMap[recipe] = identifier
        }
    }

    override fun optimize() {
        idValueMap.trim()
        valueIdMap.trim()
    }
}
