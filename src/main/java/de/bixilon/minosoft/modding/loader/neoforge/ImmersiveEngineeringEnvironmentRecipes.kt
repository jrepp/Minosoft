/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.processing.*

/** World, fuel and cultivation declarations retain their own meanings rather than fake machine progress. */
internal class ImmersiveEngineeringEnvironmentRecipes(private val wire: ImmersiveEngineeringRecipeWire) {
    private val buffer get()=wire.buffer
    fun decode(type: ResourceLocation): Recipe? = when(type.path) {
        "blast_furnace_fuel" -> FuelDurationRecipe(type,wire.items(wire.ingredient()),wire.positiveInt())
        "fertilizer" -> GrowthModifierRecipe(type,wire.ingredient(),buffer.readFloat().toDouble())
        "generator_fuel" -> {
            val fluids=List(wire.count(4096)) { wire.registered("minecraft:fluid") }
            FuelDurationRecipe(type,ProcessInput.Resources(ResourceLocation.of("minecraft:fluid"),ImmersiveEngineeringIngredients.MILLIBUCKET,fluids,1000),wire.positiveInt())
        }
        "thermoelectric_source" -> BlockTemperatureRecipe(type,List(wire.count(4096)) { wire.registered("minecraft:block") },buffer.readInt())
        "windmill_biome" -> {
            val tag=wire.flag();val id=if(tag) wire.id() else null
            val biomes=if(tag) emptyList() else List(wire.count(4096)) { wire.id() }
            BiomePowerRecipe(type,biomes,id,buffer.readFloat().toDouble())
        }
        "mineral_mix" -> {
            val outputs=weighted();val spoils=weighted();val weight=wire.positiveInt();val failure=buffer.readFloat().toDouble()
            val biomes=List(wire.intCount(256)) {
                val ids=List(wire.intCount(256)) { wire.id() };require(ids.distinct().size==ids.size);ids.toSet()
            }
            MineralDistributionRecipe(type,outputs,spoils,weight,failure,biomes,wire.registered("minecraft:block"))
        }
        "cloche" -> {
            val outputs=List(wire.intCount(16)) { wire.itemOutput() }.mapNotNull { it?.let(::ProcessOutput) }
            val seed=wire.ingredient();val soil=wire.ingredient();val time=wire.positiveInt()
            CultivationRecipe(type,seed,soil,outputs,time,visual())
        }
        else -> null
    }
    private fun weighted() = List(wire.count(64)) { WeightedItemChoice(requireNotNull(wire.itemOutput()),buffer.readFloat().toDouble()) }
    private fun visual(): GrowthVisual {
        val raw=json.readTree(wire.text(8192));require(raw.isObject)
        val mode=raw.path("type").asText()
        fun block(key: String): ResourceLocation {
            val value=raw.path(key);require(value.isTextual && value.textValue().length<=256)
            return ResourceLocation.of(value.textValue()).also { require(it.toString() in wire.catalog.registries.getValue("minecraft:block")) }
        }
        val keys=raw.fieldNames().asSequence().toSet()
        return when(mode) {
            "immersiveengineering:crop","immersiveengineering:stacking","immersiveengineering:generic","immersiveengineering:doubleflower" -> {
                require(keys==setOf("type","value"))
                val kind=when(mode.substringAfter(':')) { "crop" -> GrowthVisualKind.CROP;"stacking" -> GrowthVisualKind.STACKING;
                    "generic" -> GrowthVisualKind.SCALE_BLOCK;else -> GrowthVisualKind.DOUBLE_FLOWER }
                GrowthVisual(kind,listOf(block("value")))
            }
            "immersiveengineering:stem" -> {
                require(keys==setOf("type","crop","stem","attachedStem"))
                GrowthVisual(GrowthVisualKind.STEM,listOf(block("crop"),block("stem"),block("attachedStem")))
            }
            "immersiveengineering:hemp","immersiveengineering:chorus" -> {
                require(keys==setOf("type"));GrowthVisual(if(mode.endsWith(":hemp")) GrowthVisualKind.HEMP else GrowthVisualKind.CHORUS,emptyList())
            }
            else -> throw IllegalArgumentException("Unsupported cloche visual declaration: $mode")
        }
    }
    companion object {
        private val json=JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build().apply {
            factory.setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(16).maxStringLength(512).maxNumberLength(32).build())
        }
    }
}
