/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.StoneCuttingRecipe
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.recipes.heat.HeatRecipe
import de.bixilon.minosoft.recipes.smithing.AbstractSmithingRecipe
import de.bixilon.minosoft.recipes.smithing.SmithingTrimRecipe
import de.bixilon.minosoft.recipes.smithing.SmithingTransformRecipe

internal data class RecipeDisplay(
    val identifier: ResourceLocation,
    val category: String,
    val alternatives: List<Ingredient>,
    val result: ItemStack?,
    val recipe: Recipe,
) {
    // An empty ingredient is a real cell in the wire format.
    fun cells(preferred: ResourceLocation?): List<ItemStack?> = alternatives.map { ingredient ->
        ingredient.stacks.firstOrNull { it != null && it.item.identifier == preferred }
            ?: ingredient.stacks.firstOrNull { it != null }
    }

    val method = when (val source = recipe) {
        is ShapedRecipe -> "Crafting  ${source.width}x${source.height}"
        is ShapelessRecipe -> "Shapeless"
        is HeatRecipe -> "${source.javaClass.simpleName.removeSuffix("Recipe")}  ${source.cookingTime / 20f}s"
        is StoneCuttingRecipe -> "Stonecutting"
        is AbstractSmithingRecipe -> "Smithing"
        else -> category.replace('_', ' ')
    }

    val columns = when (recipe) {
        is ShapedRecipe -> recipe.width.coerceAtLeast(1)
        is ShapelessRecipe -> minOf(3, alternatives.size.coerceAtLeast(1))
        else -> alternatives.size.coerceAtLeast(1)
    }

    fun matches(id: ResourceLocation, lookup: JeiLookup): Boolean = when (lookup) {
        JeiLookup.RECIPES -> result?.item?.identifier == id
        JeiLookup.USES -> alternatives.any { ingredient -> ingredient.stacks.any { it?.item?.identifier == id } }
    }

    val searchText by lazy { buildString {
        append(identifier.toString())
        append(' ')
        append(category)
        for (ingredient in alternatives) {
            for (stack in ingredient.stacks) {
                if (stack != null) append(' ').append(stack.item.ingredientText())
            }
        }
        result?.let {
            append(' ')
            append(it.item.ingredientText())
        }
    }.lowercase() }

    companion object {
        fun of(identifier: ResourceLocation, recipe: Recipe): RecipeDisplay {
            val ingredients: List<Ingredient>
            val result: ItemStack?
            when (recipe) {
                is ShapedRecipe -> {
                    ingredients = recipe.ingredients.toList()
                    result = recipe.result
                }
                is ShapelessRecipe -> {
                    ingredients = recipe.ingredients.toList()
                    result = recipe.result
                }
                is HeatRecipe -> {
                    ingredients = listOf(recipe.ingredient)
                    result = recipe.result
                }
                is StoneCuttingRecipe -> {
                    ingredients = listOf(recipe.ingredient)
                    result = recipe.result
                }
                is AbstractSmithingRecipe -> {
                    ingredients = when (recipe) {
                        is SmithingTransformRecipe -> listOf(recipe.template, recipe.base, recipe.ingredient)
                        is SmithingTrimRecipe -> listOf(recipe.template, recipe.base, recipe.ingredient)
                        else -> listOf(recipe.base, recipe.ingredient)
                    }
                    result = recipe.result
                }
                else -> {
                    ingredients = emptyList()
                    result = null
                }
            }
            return RecipeDisplay(
                identifier = identifier,
                category = recipe.category?.name?.lowercase() ?: recipe::class.java.simpleName.removeSuffix("Recipe").lowercase(),
                alternatives = ingredients,
                result = result,
                recipe = recipe,
            )
        }
    }
}

internal fun recipeIconPositions(width: Float, titleHeight: Float, inputs: Int, result: Boolean, columns: Int): List<Vec2f> {
    val pitch = 20f
    val rows = maxOf(1, (inputs + columns - 1) / columns)
    val left = ((width - columns * pitch - if (result) 44f else 0f) / 2f).coerceAtLeast(2f).toInt().toFloat()
    val top = titleHeight + 9f
    return buildList {
        repeat(inputs) { index ->
            add(Vec2f(left + index % columns * pitch, top + index / columns * pitch))
        }
        if (result) add(Vec2f(left + columns * pitch + 24f, top + (rows - 1) * pitch / 2))
    }
}
