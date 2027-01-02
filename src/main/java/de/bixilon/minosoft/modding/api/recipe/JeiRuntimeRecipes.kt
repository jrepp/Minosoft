/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.stream.Stream

/** For a trusted integration that already owns a running game and JEI in an isolated class loader.
 * Only translated live recipe bindings survive the synchronous import. No game classes enter the host loader.
 */
object JeiRuntimeRecipes {
    enum class Version { JEI4, JEI17 }

    fun interface Translator {
        fun translate(uid: String, category: Any, record: Any): JeiPlugins.Binding?
    }

    fun register(owner: ResourceLocation, runtime: Any, version: Version, translator: Translator): AutoCloseable {
        val loader = requireNotNull(runtime.javaClass.classLoader)
        val reader = Reader(loader, translator)
        when (version) {
            Version.JEI4 -> reader.legacy(runtime)
            Version.JEI17 -> reader.modern(runtime)
        }
        val snapshot = reader.results.toMap()
        require(snapshot.isNotEmpty()) { "No JEI records resolved to live native recipes" }
        return RecipePages.register(owner) { id, recipe ->
            val binding = snapshot[id]
            if (binding != null && binding.recipe === recipe) listOf(binding.page) else emptyList()
        }
    }

    private class Reader(private val loader: ClassLoader, private val translator: Translator) {
        val results = HashMap<ResourceLocation, JeiPlugins.Binding>()
        private var categories = 256
        private var records = 16384
        private fun api(name: String) = Class.forName("mezz.jei.api.$name", false, loader)
        private fun method(owner: String, name: String, result: Class<*>, vararg args: Class<*>) =
            MethodHandles.publicLookup().findVirtual(api(owner), name, MethodType.methodType(result, args.toList()))

        private fun accept(uid: String, category: Any, value: Any) {
            require(--records >= 0 && uid.length in 1..256)
            val binding = translator.translate(uid, category, value) ?: return
            require(binding.page.presentation == null && binding.id.toString().length <= 256)
            require(results.putIfAbsent(binding.id, binding) == null) { "Duplicate JEI runtime recipe" }
        }

        fun legacy(runtime: Any) {
            val manager = method("IJeiRuntime", "getRecipeRegistry", api("IRecipeRegistry")).invokeWithArguments(runtime)
            val all = method("IRecipeRegistry", "getRecipeCategories", List::class.java).invokeWithArguments(manager) as List<*>
            val wrappers = method("IRecipeRegistry", "getRecipeWrappers", List::class.java, api("recipe.IRecipeCategory"))
            val uid = method("recipe.IRecipeCategory", "getUid", String::class.java)
            for (category in all) {
                require(--categories >= 0 && category != null)
                val id = uid.invokeWithArguments(category) as String
                val list = wrappers.invokeWithArguments(manager, category) as List<*>
                for (value in list) accept(id, category, requireNotNull(value))
            }
        }

        fun modern(runtime: Any) {
            val manager = method("runtime.IJeiRuntime", "getRecipeManager", api("recipe.IRecipeManager")).invokeWithArguments(runtime)
            val lookup = method("recipe.IRecipeManager", "createRecipeCategoryLookup", api("recipe.IRecipeCategoriesLookup"))
                .invokeWithArguments(manager)
            val type = method("recipe.category.IRecipeCategory", "getRecipeType", api("recipe.RecipeType"))
            val id = api("recipe.RecipeType").getMethod("getUid")
            val recipes = method("recipe.IRecipeManager", "createRecipeLookup", api("recipe.IRecipeLookup"), api("recipe.RecipeType"))
            val get = method("recipe.IRecipeLookup", "get", Stream::class.java)
            val all = method("recipe.IRecipeCategoriesLookup", "get", Stream::class.java).invokeWithArguments(lookup) as Stream<*>
            all.use { stream ->
                for (category in stream.iterator()) {
                    require(--categories >= 0 && category != null)
                    val key = type.invokeWithArguments(category)
                    val uid = requireNotNull(id.invoke(key)).toString()
                    val list = get.invokeWithArguments(recipes.invokeWithArguments(manager, key)) as Stream<*>
                    list.use {
                        for (value in it.iterator()) accept(uid, category, requireNotNull(value))
                    }
                }
            }
        }
    }
}
