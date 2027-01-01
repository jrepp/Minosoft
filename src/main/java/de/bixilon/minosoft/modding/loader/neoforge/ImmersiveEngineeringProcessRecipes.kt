/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.processing.*

/** Exact item/fluid processor schemas; source FE values normalize through the declared conversion. */
internal class ImmersiveEngineeringProcessRecipes(private val wire: ImmersiveEngineeringRecipeWire) {
    private val buffer get()=wire.buffer
    fun decode(type: ResourceLocation): Recipe? = when(type.path) {
        "alloy" -> {
            val output=wire.itemOutput();val a=wire.sizedInput();val b=wire.sizedInput();val time=wire.positiveInt()
            wire.process(type,listOf(a,b),listOfNotNull(output?.let(::ProcessOutput)),time)
        }
        "blast_furnace" -> {
            val output=wire.itemOutput();val input=wire.sizedInput();val time=wire.positiveInt()
            val slag=if(wire.flag()) wire.itemOutput() else null
            wire.process(type,listOf(input),listOfNotNull(output,slag).map(::ProcessOutput),time)
        }
        "coke_oven" -> {
            val output=wire.itemOutput();val input=wire.sizedInput();val time=wire.positiveInt();val oil=buffer.readInt().also { require(it>=0) }
            val outputs=listOfNotNull(output?.let(::ProcessOutput))+if(oil==0) emptyList() else listOf(ProcessOutput(ProcessProduct.Resource(
                ResourceLocation.of("minecraft:fluid"),ResourceLocation.of("immersiveengineering:creosote"),oil.toLong())))
            wire.process(type,listOf(input),outputs,time)
        }
        "blueprint" -> {
            val group=wire.text();val output=wire.itemOutput();val inputs=List(wire.intCount(16)) { wire.sizedInput() }
            ProcessRequirementsRecipe(wire.process(type,inputs,listOfNotNull(output?.let(::ProcessOutput))),group=group)
        }
        "metal_press" -> {
            val output=wire.itemOutput();val input=wire.sizedInput();val mold=wire.registered("minecraft:item");val energy=wire.energy()
            val item=requireNotNull(buffer.session.registries.item[mold])
            val retained=ProcessInput.Items(listOf(de.bixilon.minosoft.data.container.stack.ItemStack(item)),1)
            ProcessRequirementsRecipe(wire.process(type,listOf(input),listOfNotNull(output?.let(::ProcessOutput)),energy=energy),listOf(retained))
        }
        "crusher" -> {
            val output=wire.itemOutput();val input=wire.items(wire.ingredient());val energy=wire.energy();val secondary=wire.chanceOutputs()
            wire.process(type,listOf(input),listOfNotNull(output?.let(::ProcessOutput))+secondary,energy=energy)
        }
        "fermenter","squeezer" -> {
            val fluid=wire.fluidOutput();val item=wire.itemOutput();val input=wire.sizedInput();val energy=wire.energy()
            wire.process(type,listOf(input),listOfNotNull(fluid,item).map(::ProcessOutput),energy=energy)
        }
        "bottling_machine" -> {
            val outputs=wire.lazyOutputs();val inputs=List(wire.count(15)) { wire.sizedInput() };val fluid=wire.fluidInput()
            wire.process(type,inputs+fluid,outputs)
        }
        "mixer" -> {
            val output=wire.fluidOutput();val fluid=wire.fluidInput();val inputs=List(wire.count(15)) { wire.sizedInput() };val energy=wire.energy()
            wire.process(type,inputs+fluid,listOfNotNull(output?.let(::ProcessOutput)),energy=energy)
        }
        "refinery" -> {
            val output=wire.fluidOutput();val a=wire.fluidInput();val b=if(wire.flag()) wire.fluidInput() else null
            val catalyst=wire.ingredient();val energy=wire.energy()
            ProcessRequirementsRecipe(wire.process(type,listOfNotNull(a,b),listOfNotNull(output?.let(::ProcessOutput)),energy=energy),
                if(catalyst.stacks.isEmpty() && catalyst.containedResource==null) emptyList() else listOf(wire.items(catalyst)))
        }
        "sawmill" -> {
            val cut=wire.itemOutput();val stripped=wire.itemOutput();val input=wire.items(wire.ingredient());val energy=wire.energy()
            val stripping=List(wire.intCount(15)) { wire.itemOutput() };val secondary=List(wire.intCount(15)) { wire.itemOutput() }
            StagedProcessingRecipe(type,input,listOfNotNull(stripped).plus(stripping.filterNotNull()).map(::ProcessOutput),
                listOfNotNull(cut).plus(secondary.filterNotNull()).map(::ProcessOutput),energy)
        }
        "arc_furnace" -> arc(type)
        else -> null
    }
    private fun arc(type: ResourceLocation): Recipe {
        val outputs=wire.lazyOutputs();val secondary=wire.chanceOutputs();val input=wire.sizedInput()
        val additives=List(wire.count(15)) { wire.sizedInput() };val slag=wire.itemOutput();val time=wire.positiveInt();val energy=wire.energy()
        val process=wire.process(type,listOf(input)+additives,outputs+secondary+listOfNotNull(slag?.let(::ProcessOutput)),time,energy)
        if(!wire.flag()) return process
        val recovery=List(wire.count(64)) { FractionalRecovery(requireNotNull(wire.itemOutput()),buffer.readDouble()) }
        return RecyclingRecipe(process,recovery,true,9)
    }
}
