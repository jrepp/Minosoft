/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes.crafting

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.CompositeRecipe
import de.bixilon.minosoft.recipes.RecipeCategories
import de.bixilon.minosoft.recipes.processing.recipeList

/** Server-defined crafting rules, retained independently of display-stack projections. */
class CraftingRuleRecipe(val serializer: ResourceLocation,val base: Recipe?,val suppressRemainders: Boolean = false,
    copySlots: List<Int> = emptyList(),val nbtKeyPattern: String? = null,val quarterTurn: Boolean = false,val eighthTurn: Boolean = false,
    val damagedTool: Ingredient? = null,val dyedTarget: Ingredient? = null,val colorNbtKey: String? = null,
    val containerDeclarationsRequired: Boolean = false) : CompositeRecipe {
    override val category: RecipeCategories? = base?.category ?: RecipeCategories.MISC
    override val children: List<Recipe> = listOfNotNull(base)
    val copySlots=recipeList(copySlots,9)
    init {
        require(copySlots.all { it in 0..8 } && copySlots.distinct().size==copySlots.size)
        require(nbtKeyPattern==null || nbtKeyPattern.length<=512)
        require(colorNbtKey==null || colorNbtKey.length in 1..512)
    }
}
