/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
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

/** Exact 10.5.20.41 schemas; no upstream classes enter the host recipe catalog. */
class MekanismRecipeDecoders(private val catalog: RemoteRegistryCatalog) {
    private val resources = listOf("minecraft:fluid", "mekanism:gas", "mekanism:infuse_type", "mekanism:pigment", "mekanism:slurry").associateWith { registry ->
        catalog.registries.getValue(registry).entries.associate { it.value to ResourceLocation.of(it.key) }
    }

    fun register(owner: String): AutoCloseable = ExternalRecipeDecoders.registry.register(owner) { type, buffer ->
        if (type.namespace != "mekanism") null else {
            require(buffer.session.version.name == "1.20.4") { "Unsupported recipe protocol." }
            val ids=buffer.session.registries.remoteRegistryIds
            require(ids==null || ids.sourceFingerprint==catalog.fingerprint) { "Recipe registry generation does not match the adapter." }
            Decoder(type, buffer, MekanismRecipeIngredients(ids?.resources ?: resources, buffer)).decode()
        }
    }

    private class Decoder(val type: ResourceLocation, val buffer: PlayInByteBuffer, val wire: MekanismRecipeIngredients) {
        fun decode(): Recipe {
            return when (type.path) {
                "mek_data" -> ShapedRecipe.build(buffer)
                "clear_configuration", "bin_insert", "bin_extract" -> {
                    val category = RecipeCategories.VALUES.getOrNull(buffer.readVarInt()) ?: throw IllegalArgumentException("Invalid crafting category.")
                    DynamicCraftingRecipe(type, category)
                }
                "crushing", "enriching", "smelting" -> process(listOf(wire.item()), wire.itemStack())
                "combining" -> process(listOf(wire.item(), wire.item()), wire.itemStack())
                "chemical_infusing" -> process(listOf(wire.chemical(GAS), wire.chemical(GAS)), wire.chemicalStack(GAS))
                "pigment_mixing" -> process(listOf(wire.chemical(PIGMENT), wire.chemical(PIGMENT)), wire.chemicalStack(PIGMENT))
                "activating", "centrifuging" -> process(listOf(wire.chemical(GAS)), wire.chemicalStack(GAS))
                "evaporating" -> process(listOf(wire.fluid()), wire.fluidStack())
                "washing" -> process(listOf(wire.fluid(), wire.chemical(SLURRY)), wire.chemicalStack(SLURRY))
                "gas_conversion", "oxidizing" -> process(listOf(wire.item()), wire.chemicalStack(GAS))
                "infusion_conversion" -> process(listOf(wire.item()), wire.chemicalStack(INFUSION))
                "pigment_extracting" -> process(listOf(wire.item()), wire.chemicalStack(PIGMENT))
                "compressing", "purifying", "injecting" -> process(listOf(wire.item(), wire.chemical(GAS)), wire.itemStack())
                "metallurgic_infusing" -> process(listOf(wire.item(), wire.chemical(INFUSION)), wire.itemStack())
                "painting" -> process(listOf(wire.item(), wire.chemical(PIGMENT)), wire.itemStack())
                "crystallizing" -> process(listOf(wire.chemical(wire.chemicalType())), wire.itemStack())
                "dissolution" -> process(listOf(wire.item(), wire.chemical(GAS)), wire.boxedChemical())
                "energy_conversion" -> {
                    val input = wire.item()
                    ProcessingRecipe(type, listOf(ProcessConversion(listOf(input), emptyList())), energyOutput = ProcessEnergy(JOULE, wire.decimal()))
                }
                "nucleosynthesizing" -> {
                    val inputs = listOf(wire.item(), wire.chemical(GAS))
                    val output = wire.itemStack()
                    process(inputs, output).copy(durationTicks = buffer.readVarInt())
                }
                "separating" -> {
                    val input = wire.fluid()
                    val multiplier = wire.decimal()
                    val left = requireNotNull(wire.chemicalStack(GAS)) { "Empty separation output." }
                    val right = requireNotNull(wire.chemicalStack(GAS)) { "Empty separation output." }
                    ProcessingRecipe(type, listOf(ProcessConversion(listOf(input), listOf(ProcessOutput(left), ProcessOutput(right)))), energyMultiplier = multiplier)
                }
                "reaction" -> reaction()
                "rotary" -> rotary()
                "sawing" -> sawing()
                else -> throw IllegalArgumentException("Unsupported Mekanism recipe serializer: $type")
            }
        }

        private fun process(inputs: List<ProcessInput>, output: ProcessProduct?): ProcessingRecipe =
            ProcessingRecipe(type, listOf(ProcessConversion(inputs, listOf(ProcessOutput(requireNotNull(output) { "Empty recipe output for $type" })))))

        private fun reaction(): ProcessingRecipe {
            val inputs = listOf(wire.item(), wire.fluid(), wire.chemical(GAS))
            val energy = ProcessEnergy(JOULE, wire.decimal())
            val duration = buffer.readVarInt()
            val products = listOfNotNull(wire.itemStack(), wire.chemicalStack(GAS)).map { ProcessOutput(it) }
            require(products.isNotEmpty()) { "Reaction has no output." }
            return ProcessingRecipe(type, listOf(ProcessConversion(inputs, products)), durationTicks = duration, energyRequired = energy)
        }

        private fun rotary(): ProcessingRecipe {
            val conversions = mutableListOf<ProcessConversion>()
            if (buffer.readBoolean()) {
                val input = wire.fluid()
                conversions += process(listOf(input), wire.chemicalStack(GAS)).conversions.single()
            }
            if (buffer.readBoolean()) {
                val input = wire.chemical(GAS)
                conversions += process(listOf(input), wire.fluidStack()).conversions.single()
            }
            return ProcessingRecipe(type, conversions)
        }

        private fun sawing(): ProcessingRecipe {
            val input = wire.item()
            val main = wire.itemStack()
            val secondary = wire.itemStack()
            val chance = buffer.readDouble()
            require(chance.isFinite() && chance in 0.0..1.0) { "Invalid secondary output chance." }
            val outputs = mutableListOf<ProcessOutput>()
            if (main != null) outputs += ProcessOutput(main)
            if (secondary != null) outputs += ProcessOutput(secondary, chance)
            require(outputs.isNotEmpty() && (secondary != null || chance == 0.0)) { "Invalid sawmill outputs." }
            return ProcessingRecipe(type, listOf(ProcessConversion(listOf(input), outputs)))
        }
    }

    companion object {
        private const val GAS = "mekanism:gas"
        private const val INFUSION = "mekanism:infuse_type"
        private const val PIGMENT = "mekanism:pigment"
        private const val SLURRY = "mekanism:slurry"
        private val JOULE = ProcessEnergy.JOULE
    }
}
