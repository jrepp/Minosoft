/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

import de.bixilon.minosoft.config.profile.ProfileOptionStore
internal object RecipeOptions {
    private val store by lazy {
        ProfileOptionStore(
            "jei",
            mapOf(
                "bookmarks_enabled" to "true",
                "ingredient_tooltips" to "true",
                "bookmarks" to "",
                "ingredient_bookmarks" to "",
            ),
        )
    }

    fun bookmarksEnabled() = store.boolean("bookmarks_enabled")
    fun tooltipsEnabled() = store.boolean("ingredient_tooltips")
    fun setBookmarksEnabled(value: Boolean) = store.set("bookmarks_enabled", value)
    fun setTooltipsEnabled(value: Boolean) = store.set("ingredient_tooltips", value)
    fun toggleBookmark(identifier: ResourceLocation) = toggle("bookmarks", bookmarks(), identifier)
    fun toggleIngredientBookmark(identifier: ResourceLocation) = toggle("ingredient_bookmarks", ingredientBookmarks(), identifier)

    private fun toggle(key: String, old: Set<String>, identifier: ResourceLocation): Boolean {
        val marks = old.toMutableSet()
        if (!marks.add(identifier.toString())) marks.remove(identifier.toString())
        val next = marks.sorted().joinToString(",")
        if (next.length > ProfileOptionStore.MAX_VALUE_LENGTH) return false
        store.set(key, next)
        try {
            store.persist()
        } catch (_: java.io.IOException) {
            store.set(key, old.joinToString(","))
            return false
        }
        return true
    }

    fun persist() = store.persist()
    fun bookmarks() = store.string("bookmarks").split(',').filter(String::isNotBlank).toSet()
    fun ingredientBookmarks() = store.string("ingredient_bookmarks").split(',').filter(String::isNotBlank).toSet()
}
