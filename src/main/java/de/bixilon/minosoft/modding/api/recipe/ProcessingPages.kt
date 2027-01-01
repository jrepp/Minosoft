/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.processing.ProcessInput
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import de.bixilon.minosoft.recipes.processing.ProcessRequirementsRecipe
import de.bixilon.minosoft.recipes.processing.ProcessingRecipe
import java.math.BigDecimal

/** Shared processing records already carry their source units. Never infer mB or FE. */
internal object ProcessingPages {
    fun describe(recipe: Recipe): List<RecipePage> {
        val process = when (recipe) {
            is ProcessingRecipe -> recipe
            is ProcessRequirementsRecipe -> recipe.process
            else -> return emptyList()
        }
        return process.conversions.map { conversion ->
            val inputs = mutableListOf<Ingredient>()
            val outputs = mutableListOf<ItemStack>()
            val notes = mutableListOf<String>()
            fun input(value: ProcessInput, retained: Boolean) {
                val role = if (retained) "Keep" else "In"
                when (value) {
                    is ProcessInput.Items -> {
                        val stacks = value.alternatives.map { if (it.count == value.count) it else it.copy(count = value.count) }
                        inputs += Ingredient(stacks.toTypedArray(), value.nbtCondition, value.containedResource)
                        if (retained) notes += "Keep slot ${inputs.size}"
                        if (stacks.isEmpty()) notes += "Slot ${inputs.size} has no matches"
                        if (value.nbtCondition != null) notes += "Slot ${inputs.size} requires matching data"
                        value.containedResource?.let {
                            notes += "Slot ${inputs.size} contains ${it.amount} ${it.unit.path} ${it.tag ?: it.resources.firstOrNull() ?: it.registry}"
                        }
                    }
                    is ProcessInput.Resource -> notes += "$role ${value.amount} ${value.registry.path} ${if (value.tag) "#" else ""}${value.id}"
                    is ProcessInput.Resources -> {
                        val choices = value.choices.joinToString(" or ", limit = 3).ifEmpty { "no matches" }
                        notes += "$role ${value.amount} ${value.unit.path} $choices"
                    }
                    is ProcessInput.AnyOf -> {
                        val choices = mutableListOf<ItemStack>()
                        val resources = mutableListOf<String>()
                        var nodes = 0
                        var partial = false
                        var conditional = false
                        fun collect(choice: ProcessInput, depth: Int) {
                            if (++nodes > 4096 || depth > 16) {
                                partial = true
                                return
                            }
                            when (choice) {
                                is ProcessInput.AnyOf -> for (child in choice.alternatives) {
                                    collect(child, depth + 1)
                                    if (nodes > 4096) break
                                }
                                is ProcessInput.Items -> {
                                    conditional = conditional || choice.nbtCondition != null || choice.containedResource != null
                                    for (stack in choice.alternatives) {
                                        if (choices.size == 4096) {
                                            partial = true
                                            break
                                        }
                                        choices += if (stack.count == choice.count) stack else stack.copy(count = choice.count)
                                    }
                                }
                                is ProcessInput.Resource -> if (resources.size < 4) {
                                    resources += "${choice.amount} ${choice.registry.path} ${if (choice.tag) "#" else ""}${choice.id}"
                                } else partial = true
                                is ProcessInput.Resources -> if (resources.size < 4) {
                                    resources += "${choice.amount} ${choice.unit.path} ${choice.choices.joinToString(" or ", limit = 3)}"
                                } else partial = true
                            }
                        }
                        collect(value, 0)
                        if (choices.isNotEmpty()) {
                            inputs += Ingredient(choices.toTypedArray())
                            resources.add(0, "slot ${inputs.size}")
                        }
                        if (resources.size != 1 || choices.isEmpty() || retained) {
                            notes += "$role " + resources.joinToString(" or ").ifEmpty { "no matches" }
                        }
                        if (conditional) notes += "Conditional alternatives"
                        if (partial) notes += "Some alternatives omitted"
                    }
                }
            }
            conversion.inputs.forEach { input(it, false) }
            if (recipe is ProcessRequirementsRecipe) recipe.retained.forEach { input(it, true) }
            for (output in conversion.outputs) {
                val chance = if (output.chance == 1.0) "" else " ${BigDecimal.valueOf(output.chance).movePointRight(2).stripTrailingZeros().toPlainString()}%"
                when (val product = output.product) {
                    is ProcessProduct.Item -> {
                        outputs += product.stack
                        if (chance.isNotEmpty()) notes += "${product.stack.item.identifier.path}$chance"
                    }
                    is ProcessProduct.Resource -> notes += "Out ${product.amount} ${product.registry.path} ${product.id}$chance"
                }
            }
            process.durationTicks?.let { notes += "$it ticks" }
            process.energyRequired?.let { notes += "Cost ${it.amount} ${it.unit.path}" }
            process.energyOutput?.let { notes += "Produces ${it.amount} ${it.unit.path}" }
            process.energyMultiplier?.let { notes += "Energy x$it" }
            val description = notes.joinToString("  ·  ").let { if (it.length <= 2048) it else it.take(2047) + "…" }
            RecipePage(process.serializer, inputs, outputs, description = description)
        }
    }
}
