/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.Recipe
import java.util.Collections

/** A read-only presentation of one direction of a recipe. Empty ingredients reserve grid cells. */
class RecipePage(
    val category: ResourceLocation,
    inputs: List<Ingredient>,
    outputs: List<ItemStack>,
    val columns: Int = inputs.size.coerceIn(1, 3),
    val description: String = "",
    resourceInputs: List<ResourceSlot> = emptyList(),
    resourceOutputs: List<ResourceSlot> = emptyList(),
) {
    init {
        require(category.toString().length <= 256 && columns in 1..3)
        require(inputs.size <= 32 && outputs.size <= 16)
        require(resourceInputs.size <= 32 && resourceOutputs.size <= 16)
        require(inputs.all { it.stacks.size <= 4096 })
        require(description.length <= 2048 && description.none { it.isISOControl() || it == '§' })
    }

    var presentation: JeiPresentation? = null
        internal set
    val inputs: List<Ingredient> = Collections.unmodifiableList(inputs.map { it.copy(stacks = it.stacks.copyOf()) })
    val resourceInputs: List<ResourceSlot> = Collections.unmodifiableList(ArrayList(resourceInputs))
    val resourceOutputs: List<ResourceSlot> = Collections.unmodifiableList(ArrayList(resourceOutputs))
    val outputs: List<ItemStack> = Collections.unmodifiableList(ArrayList(outputs))
}

/** Providers describe registered recipes only. They grant no permission to move items. */
object RecipePages {
    fun interface Provider {
        /** Return an empty list to defer to the next provider. */
        fun describe(id: ResourceLocation, recipe: Recipe): List<RecipePage>
    }

    private val providers = PublishedCallbacks<ResourceLocation, Provider>("recipe-pages", ResourceLocation::class.java, 32)

    fun register(owner: ResourceLocation, provider: Provider): AutoCloseable = register(owner, {}, provider)

    internal fun register(owner: ResourceLocation, retired: () -> Unit, provider: Provider): AutoCloseable {
        require(owner.toString().length <= 256)
        val callback = RecipeCallback("pages/$owner")
        return providers.register(owner, Provider { id, recipe ->
            callback.run(emptyList()) {
                val result = provider.describe(id, recipe)
                require(result.size <= 2) { "At most two directions per recipe" }
                result.toList()
            }
        }, retired)
    }

    fun snapshot(): Provider {
        val handles = providers.snapshot()
        return Provider { id, recipe ->
            for (handle in handles) {
                val pages = handle.invoke { it.describe(id, recipe) }
                if (!pages.isNullOrEmpty()) return@Provider pages
            }
            ProcessingPages.describe(recipe)
        }
    }
}
