/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes

/** Structural children let all source formats share one packet/catalog expansion budget. */
interface CompositeRecipe : Recipe {
    val children: List<Recipe>
}

internal object RecipeTreeBudget {
    fun count(root: Recipe,maximum: Int): Int {
        require(maximum in 1..65_536)
        val pending=ArrayDeque<Recipe>();pending.add(root)
        var count=0
        while(pending.isNotEmpty()) {
            require(++count<=maximum) { "Recipe description expansion exceeds its budget." }
            val node=pending.removeLast()
            if(node is CompositeRecipe) {
                val children=node.children
                require(children.size<=maximum-count-pending.size) { "Recipe children exceed the remaining description budget." }
                pending.addAll(children)
            }
        }
        return count
    }
}
