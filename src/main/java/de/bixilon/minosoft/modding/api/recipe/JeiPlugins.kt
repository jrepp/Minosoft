/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Recipe
import java.lang.invoke.MethodHandle
import mezz.jei.api.recipe.RecipeType
import mezz.jei.api.registration.IRecipeRegistration
import mezz.jei.api.registration.IRecipeCategoryRegistration
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import mezz.jei.api.registration.IModInfoRegistration

/** Explicit bridge for already loaded, trusted plugin instances. Does not scan or execute arbitrary pack jars. */
object JeiPlugins {
    @JvmStatic
    fun registerModInfo(owner: ResourceLocation, plugin: Any): AutoCloseable {
        val callback = callback(plugin, "registerModInfo", IModInfoRegistration::class.java)
        return RecipeAliases.registerModInfo(owner) { invokeRegistration(callback, it) }
    }

    class Binding(val id: ResourceLocation, val recipe: Recipe, val page: RecipePage)

    fun interface Adapter {
        /** Resolve against the current session. Return null for unsupported records. */
        fun resolve(type: ResourceLocation, value: Any): Binding?
    }

    /** Publish only after the entire callback succeeds. Pages expire with the matching recipe instance. */
    @JvmStatic
    fun registerRecipes(owner: ResourceLocation, plugin: Any, adapter: Adapter): AutoCloseable {
        return publish(owner, plugin) { _, id, value -> adapter.resolve(id, value) }
    }

    /** Resolve the live recipe before executing a category's portable layout callback. */
    @JvmStatic
    fun registerLayouts(owner: ResourceLocation, plugin: Any, adapter: JeiLayouts.Adapter): AutoCloseable {
        val ingredients = JeiIngredients()
        val categories = JeiLayouts(ingredients)
        val categoryCallback = callback(plugin, "registerCategories", IRecipeCategoryRegistration::class.java)
        try {
            invokeRegistration(callback(plugin, "registerIngredients", mezz.jei.api.registration.IModIngredientRegistration::class.java), ingredients)
            ingredients.freeze()
            invokeRegistration(categoryCallback, categories)
            categories.freeze()
            return publish(owner, plugin) { type, id, value -> categories.bind(type, id, value, adapter) }
        } finally {
            categories.close()
            ingredients.close()
        }
    }

    private fun publish(owner: ResourceLocation, plugin: Any, resolve: (RecipeType<*>, ResourceLocation, Any) -> Binding?): AutoCloseable {
        val callback = callback(plugin, "registerRecipes", IRecipeRegistration::class.java)
        val type = RecipeType::class.java
        require(Class.forName(type.name, false, plugin.javaClass.classLoader) === type) {
            "JEI plugin must share the host recipe type"
        }
        val registration = Registration(resolve)
        val pages = try {
            invokeRegistration(callback, registration)
            registration.finish()
        } finally {
            registration.close()
        }
        if (pages.isEmpty()) return AutoCloseable {}
        return RecipePages.register(owner, { pages.values.forEach { it.page.presentation?.retire() } }) { id, recipe ->
            val binding = pages[id]
            if (binding != null && binding.recipe === recipe) listOf(binding.page) else emptyList()
        }
    }

    private class Registration(private var adapter: ((RecipeType<*>, ResourceLocation, Any) -> Binding?)?) : IRecipeRegistration {
        private val threadId = Thread.currentThread().threadId()
        private val entries = HashMap<ResourceLocation, Binding>()
        private var remaining = 16384
        private var calls = 1024
        private var ready = true

        override fun <T> addRecipes(type: RecipeType<T>, recipes: List<T>) {
            check(Thread.currentThread().threadId() == threadId && ready)
            ready = false
            val resolver = checkNotNull(adapter)
            require(--calls >= 0 && recipes.size in 0..remaining)
            val category = ResourceLocation(type.namespace(), type.path())
            for (value in recipes) {
                require(--remaining >= 0 && value != null && type.recipeClass.isInstance(value))
                val binding = resolver(type, category, value) ?: continue
                require(binding.page.category == category && binding.id.toString().length <= 256)
                require(entries.putIfAbsent(binding.id, binding) == null) { "Duplicate JEI recipe binding" }
            }
            ready = true
        }

        fun finish(): Map<ResourceLocation, Binding> {
            check(ready)
            return entries.toMap()
        }

        fun close() {
            ready = false
            adapter = null
            entries.clear()
        }
    }

    private fun invokeRegistration(callback: MethodHandle, registration: Any) {
        try {
            callback.invokeWithArguments(registration)
        } catch (failure: LinkageError) {
            throw IllegalArgumentException("Plugin requires an unsupported JEI or Minecraft API", failure)
        }
    }

    /** Avoid enumerating plugin methods. Other descriptors may reference absent Minecraft classes. */
    private fun callback(plugin: Any, name: String, registration: Class<*>): MethodHandle {
        val loader = plugin.javaClass.classLoader
        val api = Class.forName("mezz.jei.api.IModPlugin", false, loader)
        require(api.isInterface && api.isInstance(plugin)) { "Expected a JEI IModPlugin instance" }
        require(Class.forName(registration.name, false, loader) === registration) {
            "JEI plugin must share the host registration interface"
        }
        val signature = MethodType.methodType(Void.TYPE, registration)
        return MethodHandles.publicLookup().findVirtual(api, name, signature).bindTo(plugin)
    }
}
