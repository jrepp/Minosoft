/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes.processing

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.ItemNbtCondition
import de.bixilon.minosoft.recipes.RecipeCategories
import java.math.BigDecimal

/** Source-independent process data. Resource registries and energy units are explicit identifiers. */
sealed interface ProcessInput {
    data class Items @JvmOverloads constructor(val alternatives: List<ItemStack>, val count: Int, val nbtCondition: ItemNbtCondition? = null, val containedResource: de.bixilon.minosoft.recipes.ContainedResourceCondition? = null) : ProcessInput {
        init { require(alternatives.size <= 4096 && count > 0) }
    }
    data class Resource(val registry: ResourceLocation, val id: ResourceLocation, val amount: Long, val tag: Boolean = false, val nbt: Any? = null) : ProcessInput {
        init { require(amount > 0) }
    }
    /** Expanded resource selection; an empty selection is explicitly unsatisfiable. */
    class Resources(val registry: ResourceLocation,val unit: ResourceLocation,choices: List<ResourceLocation>,val amount: Long,
        val nbt: de.bixilon.minosoft.recipes.ExactRecipeNbt? = null) : ProcessInput {
        val choices=recipeList(choices,4096)
        init { require(amount>0 && choices.distinct().size==choices.size) }
    }
    data class AnyOf(val alternatives: List<ProcessInput>) : ProcessInput {
        init { require(alternatives.size in 1..256) }
    }
}

sealed interface ProcessProduct {
    data class Item(val stack: ItemStack) : ProcessProduct
    data class Resource(val registry: ResourceLocation, val id: ResourceLocation, val amount: Long, val nbt: Any? = null) : ProcessProduct {
        init { require(amount > 0) }
    }
}

data class ProcessOutput(val product: ProcessProduct, val chance: Double = 1.0) {
    init { require(chance.isFinite() && chance > 0.0 && chance <= 1.0) }
}

data class ProcessEnergy(val unit: ResourceLocation, val amount: BigDecimal) {
    init { require(amount.signum() >= 0 && amount.precision() <= 32 && amount.scale() in 0..8) }
    companion object {
        val JOULE = de.bixilon.minosoft.modding.api.energy.EnergyUnits.JOULE
    }
}

/** Separate conversions represent reversible processes without merging both directions' inputs. */
data class ProcessConversion(val inputs: List<ProcessInput>, val outputs: List<ProcessOutput>) {
    init { require(inputs.size in 1..16 && outputs.size <= 16) }
}

data class ProcessingRecipe(
    val serializer: ResourceLocation,
    val conversions: List<ProcessConversion>,
    val durationTicks: Int? = null,
    val energyRequired: ProcessEnergy? = null,
    val energyOutput: ProcessEnergy? = null,
    val energyMultiplier: BigDecimal? = null,
    /** The amounts of chemicals are used up every tick instead of once. */
    val usedPerTick: Boolean = false,
) : Recipe {
    override val category: RecipeCategories? = null
    init {
        require(conversions.size in 1..2)
        require(durationTicks == null || durationTicks > 0)
        require(energyMultiplier == null || energyMultiplier.signum() > 0)
    }
}

/** Server-defined crafting behavior, like vanilla's special crafting recipes. */
data class DynamicCraftingRecipe(val serializer: ResourceLocation, override val category: RecipeCategories) : Recipe
