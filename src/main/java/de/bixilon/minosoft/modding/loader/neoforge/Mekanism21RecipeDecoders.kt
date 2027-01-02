/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.neoforge.MekanismItemComponents.chemical
import de.bixilon.minosoft.modding.loader.neoforge.MekanismItemComponents.fluid
import de.bixilon.minosoft.modding.loader.neoforge.MekanismItemComponents.list
import de.bixilon.minosoft.modding.loader.neoforge.MekanismItemComponents.name
import de.bixilon.minosoft.protocol.protocol.buffers.NetworkVarLong
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.RecipeCategories
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.processing.DynamicCraftingRecipe
import de.bixilon.minosoft.recipes.processing.ProcessConversion
import de.bixilon.minosoft.recipes.processing.ProcessEnergy
import de.bixilon.minosoft.recipes.processing.ProcessInput
import de.bixilon.minosoft.recipes.processing.ProcessOutput
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import de.bixilon.minosoft.recipes.processing.ProcessingRecipe

/** Recipes of Mekanism 10.7. Gases, infusions, pigments and slurries are one registry of chemicals there. */
object Mekanism21RecipeDecoders {
    private val CHEMICAL = ResourceLocation.of("mekanism:chemical")
    private val FLUID = ResourceLocation.of("minecraft:fluid")
    private val MILLIBUCKET = ImmersiveEngineeringIngredients.MILLIBUCKET

    fun register(owner: String): AutoCloseable = ExternalRecipeDecoders.registry.register(owner) { type, buffer ->
        if (type.namespace == "mekanism") Decoder(type, buffer).decode() else null
    }

    private class Decoder(val type: ResourceLocation, val buffer: PlayInByteBuffer) {
        fun decode(): Recipe = when (type.path) {
            "mek_data" -> ShapedRecipe.build(buffer)
            "clear_configuration", "bin_insert", "bin_extract" ->
                DynamicCraftingRecipe(type, requireNotNull(RecipeCategories.VALUES.getOrNull(buffer.readVarInt())) { "Invalid crafting category." })

            "crushing", "enriching", "smelting" -> process(listOf(item()), itemStack())
            "combining" -> process(listOf(item(), item()), itemStack())
            "chemical_infusing", "pigment_mixing" -> process(listOf(chemicals(), chemicals()), chemicalStack())
            "activating", "centrifuging" -> process(listOf(chemicals()), chemicalStack())
            "crystallizing" -> process(listOf(chemicals()), itemStack())
            "evaporating" -> process(listOf(fluids()), fluidStack())
            "washing" -> process(listOf(fluids(), chemicals()), chemicalStack())
            "chemical_conversion", "oxidizing", "pigment_extracting" -> process(listOf(item()), chemicalStack())
            "compressing", "purifying", "injecting", "metallurgic_infusing", "painting" ->
                process(listOf(item(), chemicals()), itemStack()).copy(usedPerTick = buffer.readBoolean())
            "dissolution" -> process(listOf(item(), chemicals()), chemicalStack()).copy(usedPerTick = buffer.readBoolean())
            "nucleosynthesizing" -> process(listOf(item(), chemicals()), itemStack()).copy(durationTicks = buffer.readVarInt(), usedPerTick = buffer.readBoolean())
            "energy_conversion" -> ProcessingRecipe(type, listOf(ProcessConversion(listOf(item()), emptyList())), energyOutput = energy())
            "separating" -> {
                val input = fluids()
                val multiplier = NetworkVarLong.read(buffer).toBigDecimal()
                ProcessingRecipe(type, listOf(ProcessConversion(listOf(input), listOf(output(chemicalStack()), output(chemicalStack())))), energyMultiplier = multiplier)
            }
            "reaction" -> {
                val inputs = listOf(item(), fluids(), chemicals())
                val energy = energy()
                val duration = buffer.readVarInt()
                val products = listOfNotNull(itemStack(), chemicalStack()).map { ProcessOutput(it) }
                require(products.isNotEmpty()) { "Reaction has no output." }
                ProcessingRecipe(type, listOf(ProcessConversion(inputs, products)), durationTicks = duration, energyRequired = energy)
            }
            "rotary" -> {
                val conversions = mutableListOf<ProcessConversion>()
                if (buffer.readBoolean()) conversions += ProcessConversion(listOf(fluids()), listOf(output(chemicalStack())))
                if (buffer.readBoolean()) conversions += ProcessConversion(listOf(chemicals()), listOf(output(fluidStack())))
                ProcessingRecipe(type, conversions)
            }
            "sawing" -> {
                val input = item()
                val main = itemStack()
                val secondary = itemStack()
                val chance = buffer.readDouble()
                val outputs = listOfNotNull(main?.let { ProcessOutput(it) }, secondary?.let { ProcessOutput(it, chance) })
                require(outputs.isNotEmpty()) { "Sawing has no output." }
                ProcessingRecipe(type, listOf(ProcessConversion(listOf(input), outputs)))
            }
            else -> throw IllegalArgumentException("Unsupported Mekanism recipe serializer: $type")
        }

        private fun process(inputs: List<ProcessInput>, output: ProcessProduct?) = ProcessingRecipe(type, listOf(ProcessConversion(inputs, listOf(output(output)))))
        private fun output(product: ProcessProduct?) = ProcessOutput(requireNotNull(product) { "Empty recipe output for $type" })
        private fun energy() = ProcessEnergy(ProcessEnergy.JOULE, NetworkVarLong.read(buffer).toBigDecimal())

        private fun itemStack() = buffer.readItemStack()?.let { ProcessProduct.Item(it) }
        private fun chemicalStack() = buffer.chemical()?.let { ProcessProduct.Resource(CHEMICAL, it.id, it.amount) }
        private fun fluidStack() = buffer.fluid()?.let { ProcessProduct.Resource(FLUID, it.id, it.amount) }

        private fun item(): ProcessInput {
            val ingredient = buffer.readIngredient()
            return ProcessInput.Items(ingredient.stacks.map { requireNotNull(it) { "Empty item ingredient choice." } }, buffer.readVarInt(), ingredient.nbtCondition, ingredient.containedResource)
        }

        private fun chemicals(): ProcessInput {
            val choices = buffer.list { buffer.name("mekanism:chemical", buffer.readVarInt()) }
            return ProcessInput.Resources(CHEMICAL, MILLIBUCKET, choices, NetworkVarLong.read(buffer))
        }

        private fun fluids(): ProcessInput {
            val count = buffer.readVarInt()
            require(count in 0..4096) { "Unsupported fluid ingredient: $count" } // -1: a custom one
            val choices = List(count) { requireNotNull(buffer.fluid()) { "Empty fluid ingredient choice." }.id }
            return ProcessInput.Resources(FLUID, MILLIBUCKET, choices.distinct(), buffer.readVarInt().toLong())
        }
    }
}
