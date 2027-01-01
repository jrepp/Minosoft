/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes.processing

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.CompositeRecipe
import de.bixilon.minosoft.recipes.RecipeCategories
import java.util.Collections

internal fun <T> recipeList(values: List<T>,max: Int): List<T> {
    require(values.size<=max);return Collections.unmodifiableList(ArrayList(values))
}

/** Compound source declarations stay separate from executable local machine authority. */
class RecipeGroup(val serializer: ResourceLocation,val generator: ResourceLocation,recipes: List<Recipe>) : CompositeRecipe {
    override val category: RecipeCategories? = null
    override val children=recipeList(recipes,8192)
    val recipes: List<Recipe> get()=children
}

class ProcessRequirementsRecipe(val process: ProcessingRecipe,retained: List<ProcessInput> = emptyList(),val group: String? = null) : CompositeRecipe {
    override val category: RecipeCategories? = null
    override val children: List<Recipe> = listOf(process)
    val retained=recipeList(retained,16)
    init { require(group==null || group.length<=512) }
}

/** Ordered transformations, e.g. stripping then cutting; their output sets do not merge. */
class StagedProcessingRecipe(val serializer: ResourceLocation,val input: ProcessInput,first: List<ProcessOutput>,second: List<ProcessOutput>,
    val energy: ProcessEnergy) : Recipe {
    override val category: RecipeCategories? = null
    val first=recipeList(first,16);val second=recipeList(second,16)
}

data class FractionalRecovery(val product: ProcessProduct.Item,val amount: Double) {
    init { require(amount.isFinite() && amount>=0.0 && amount<=1_000_000.0) }
}
/** Expected yields are amounts, not independent output probabilities. */
class RecyclingRecipe(val process: ProcessingRecipe,outputs: List<FractionalRecovery>,val scalesWithRemainingDurability: Boolean,
    val materialFractionDenominator: Int) : CompositeRecipe {
    override val category: RecipeCategories? = null
    override val children: List<Recipe> = listOf(process)
    val outputs=recipeList(outputs,64)
    init { require(materialFractionDenominator in 1..4096) }
}

enum class GrowthVisualKind { CROP, STACKING, STEM, SCALE_BLOCK, DOUBLE_FLOWER, HEMP, CHORUS }
class GrowthVisual(val kind: GrowthVisualKind,blocks: List<ResourceLocation>) {
    val blocks=recipeList(blocks,3)
}
class CultivationRecipe(val serializer: ResourceLocation,val seed: Ingredient,val soil: Ingredient,outputs: List<ProcessOutput>,
    val durationTicks: Int,val visual: GrowthVisual) : Recipe {
    override val category: RecipeCategories? = null
    val outputs=recipeList(outputs,16)
    init { require(durationTicks>0) }
}

class FuelDurationRecipe(val serializer: ResourceLocation,val input: ProcessInput,val durationTicks: Int) : Recipe {
    override val category: RecipeCategories? = null
    init { require(durationTicks>0) }
}
class GrowthModifierRecipe(val serializer: ResourceLocation,val input: Ingredient,val multiplier: Double) : Recipe {
    override val category: RecipeCategories? = null
    init { require(multiplier.isFinite() && multiplier>=0.0 && multiplier<=1_000_000.0) }
}
class BlockTemperatureRecipe(val serializer: ResourceLocation,blocks: List<ResourceLocation>,val temperatureKelvin: Int) : Recipe {
    override val category: RecipeCategories? = null
    val blocks=recipeList(blocks,4096)
    init { require(temperatureKelvin in 0..1_000_000) }
}
class BiomePowerRecipe(val serializer: ResourceLocation,biomes: List<ResourceLocation>,val tag: ResourceLocation?,val multiplier: Double) : Recipe {
    override val category: RecipeCategories? = null
    val biomes=recipeList(biomes,4096)
    init { require(tag==null || biomes.isEmpty());require(multiplier.isFinite() && multiplier>=0.0 && multiplier<=1_000_000.0) }
}
data class WeightedItemChoice(val product: ProcessProduct.Item,val weight: Double) {
    init { require(weight.isFinite() && weight>=0.0 && weight<=1_000_000.0) }
}
/** No biome groups means unrestricted; groups are OR and tags within each group are AND. */
class MineralDistributionRecipe(val serializer: ResourceLocation,outputs: List<WeightedItemChoice>,spoils: List<WeightedItemChoice>,val weight: Int,
    val failureChance: Double,biomeConjunctions: List<Set<ResourceLocation>>,val backgroundBlock: ResourceLocation) : Recipe {
    override val category: RecipeCategories? = null
    val outputs=recipeList(outputs,64);val spoils=recipeList(spoils,64)
    val biomeConjunctions=recipeList(biomeConjunctions.map { require(it.size<=256);Collections.unmodifiableSet(LinkedHashSet(it)) },256)
    init { require(weight>0 && failureChance.isFinite() && failureChance in 0.0..1.0) }
}
