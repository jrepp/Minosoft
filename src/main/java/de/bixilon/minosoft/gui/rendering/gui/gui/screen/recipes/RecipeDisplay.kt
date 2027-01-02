/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.identified.displayIdentifier
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.modding.api.recipe.RecipePage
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
    val outputs: List<ItemStack>,
    private val page: RecipePage? = null,
    val recipe: Recipe,
) {
    // An empty ingredient is a real cell in the wire format.
    fun cells(preferred: ResourceLocation?): List<ItemStack?> = alternatives.map { ingredient ->
        ingredient.stacks.firstOrNull { it != null && it.item.identifier == preferred }
            ?: ingredient.stacks.firstOrNull { it != null }
    }

    val method = if (page != null) {
        page.category.path.replace('_', ' ') + if (page.description.isEmpty()) "" else "\n" + page.description
    } else when (val source = recipe) {
        is ShapedRecipe -> "Crafting  ${source.width}x${source.height}"
        is ShapelessRecipe -> "Shapeless"
        is HeatRecipe -> "${source.javaClass.simpleName.removeSuffix("Recipe")}  ${source.cookingTime / 20f}s"
        is StoneCuttingRecipe -> "Stonecutting"
        is AbstractSmithingRecipe -> "Smithing"
        else -> category.replace('_', ' ')
    }

    val columns = page?.columns ?: when (recipe) {
        is ShapedRecipe -> recipe.width.coerceAtLeast(1)
        is ShapelessRecipe -> minOf(3, alternatives.size.coerceAtLeast(1))
        else -> alternatives.size.coerceAtLeast(1)
    }

    val presentation get() = page?.presentation
    val resourcesIn = page?.resourceInputs.orEmpty()
    val resourcesOut = page?.resourceOutputs.orEmpty()

    fun matches(target: RecipeTarget, lookup: RecipeLookup): Boolean = when (target) {
        is RecipeTarget.Stack -> matches(target.item.identifier, lookup)
        is RecipeTarget.Material -> (if (lookup == RecipeLookup.USES) resourcesIn else resourcesOut).any { it.contains(target.key) }
    }

    fun resourceSummary() = buildString {
        for ((index, slot) in (resourcesIn + resourcesOut).withIndex()) {
            append("\n").append(when {
                slot.retained -> "Keep "
                index < resourcesIn.size -> "In "
                else -> "Out "
            })
            val first = slot.choices.first()
            if (slot.choices.size == 1) append(first.label) else {
                if (slot.choices.all { it.unit == first.unit && it.amount == first.amount && it.resource.registry == first.resource.registry }) {
                    append(first.amount).append(' ').append((first.unit ?: first.resource.registry).path).append("  ")
                }
                append(slot.choices.size).append(" alternatives")
            }
            if (slot.chance < 1.0) append("  ").append(java.math.BigDecimal.valueOf(slot.chance).movePointRight(2).stripTrailingZeros().toPlainString()).append('%')
        }
    }

    fun matches(id: ResourceLocation, lookup: RecipeLookup): Boolean = when (lookup) {
        RecipeLookup.RECIPES -> outputs.any { it.item.identifier == id }
        RecipeLookup.USES -> alternatives.any { ingredient -> ingredient.stacks.any { it?.item?.identifier == id } }
    }

    val namespaces by lazy {
        buildSet {
            add(identifier.namespace)
            for (ingredient in alternatives) for (stack in ingredient.stacks) {
                if (stack != null) add(stack.item.displayIdentifier.namespace)
            }
            for (output in outputs) add(output.item.displayIdentifier.namespace)
            for (slot in resourcesIn + resourcesOut) for (choice in slot.choices) add(choice.resource.id.namespace)
        }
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
        append(' ').append(method)
        for (slot in resourcesIn + resourcesOut) for (choice in slot.choices) {
            append(' ').append(choice.label).append(' ').append(choice.resource.registry)
        }
        outputs.forEach {
            append(' ')
            append(it.item.ingredientText())
        }
    }.lowercase() }

    companion object {
        fun pages(id: ResourceLocation, recipe: Recipe, providers: RecipePages.Provider): List<RecipeDisplay> {
            val pages = providers.describe(id, recipe)
            if (pages.isEmpty()) return listOf(of(id, recipe))
            return pages.map { RecipeDisplay(id, it.category.toString(), it.inputs, it.outputs, it, recipe) }
        }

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
                outputs = listOfNotNull(result),
                recipe = recipe,
            )
        }
    }
}

internal fun recipeIconPositions(width: Float, titleHeight: Float, inputs: Int, outputs: Int, columns: Int): List<Vec2f> {
    val pitch = 20f
    val gap = if (inputs > 0 && outputs > 0) 24f else 0f
    val inputColumns = if (inputs == 0) 0 else columns
    val available = ((width - 4f - gap) / pitch).toInt() - inputColumns
    val outputColumns = minOf(outputs, available.coerceIn(1, 3))
    val inputRows = (inputs + columns - 1) / columns
    val outputRows = if (outputs == 0) 0 else (outputs + outputColumns - 1) / outputColumns
    val left = ((width - (inputColumns + outputColumns) * pitch - gap) / 2f).coerceAtLeast(2f).toInt().toFloat()
    val top = titleHeight + 9f
    return buildList {
        fun grid(count: Int, cols: Int, x: Float, rows: Int) {
            val y = top + (maxOf(inputRows, outputRows) - rows) * pitch / 2
            repeat(count) { add(Vec2f(x + it % cols * pitch, y + it / cols * pitch)) }
        }
        grid(inputs, columns, left, inputRows)
        grid(outputs, outputColumns, left + inputColumns * pitch + gap, outputRows)
    }
}
