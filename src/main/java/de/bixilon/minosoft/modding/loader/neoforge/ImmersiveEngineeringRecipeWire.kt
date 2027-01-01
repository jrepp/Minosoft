/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.RecipeCategories
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.recipes.processing.*
import java.math.BigDecimal

/** Bounded exact IE wire primitives; all source units and registry numbers end here. */
internal class ImmersiveEngineeringRecipeWire(val buffer: PlayInByteBuffer,val catalog: RemoteRegistryCatalog,
    resources: Map<String,Map<Int,ResourceLocation>>,private val joulesPerFlux: BigDecimal) {
    private val chemical=MekanismRecipeIngredients(resources,buffer)
    init { require(joulesPerFlux.signum()>0 && joulesPerFlux.precision()<=32 && joulesPerFlux.scale() in 0..8) }
    fun count(max: Int) = buffer.readVarInt().also { require(it in 0..max) { "IE collection exceeds its budget." } }
    fun intCount(max: Int) = buffer.readInt().also { require(it in 0..max) { "IE collection exceeds its budget." } }
    fun positiveInt() = buffer.readInt().also { require(it>0) }
    fun flag() = buffer.readUnsignedByte().also { require(it in 0..1) }==1
    fun text(max: Int = 512): String { val size=count(max*3);return buffer.readString(size).also { require(it.length<=max) } }
    fun id(): ResourceLocation = text(256).let {
        require(it.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")));ResourceLocation.of(it)
    }
    fun registered(registry: String): ResourceLocation = id().also { require(it.toString() in catalog.registries.getValue(registry)) { "Unknown $registry identity $it" } }
    fun ingredient(): Ingredient = NeoForgeItemIngredients.read(buffer)
    fun items(ingredient: Ingredient,count: Int = 1): ProcessInput.Items = ProcessInput.Items(
        ingredient.stacks.map { requireNotNull(it) },count,ingredient.nbtCondition,ingredient.containedResource)
    fun sizedInput(): ProcessInput.Items { val size=positiveInt();require(size<=1_000_000);return items(ingredient(),size) }
    fun itemOutput(): ProcessProduct.Item? = buffer.readItemStack { BoundedNetworkNbt.read(buffer) }?.let { ProcessProduct.Item(it) }
    fun fluidOutput(): ProcessProduct.Resource? = if(!flag()) null else requireNotNull(chemical.fluidStack()) { "Present IE fluid output is empty." }
    fun fluidInput(): ProcessInput {
        val fluids=List(count(256)) { registered("minecraft:fluid") }
        require(fluids.distinct().size==fluids.size)
        val amount=positiveInt().toLong()
        val nbt=if(flag()) BoundedNetworkNbt.read(buffer).also { require(it is Map<*,*>) } else null
        val exact=nbt?.let { value ->
            val compound=value as Map<*,*>
            de.bixilon.minosoft.recipes.ExactRecipeNbt(compound.entries.associate { (key,child) -> require(key is String && child!=null);key to child })
        }
        return ProcessInput.Resources(ResourceLocation.of("minecraft:fluid"),ImmersiveEngineeringIngredients.MILLIBUCKET,fluids,amount,exact)
    }
    fun energy() = ProcessEnergy(ProcessEnergy.JOULE,BigDecimal.valueOf(buffer.readInt().also { require(it>=0) }.toLong()).multiply(joulesPerFlux))
    fun chanceOutputs(max: Int = 16): List<ProcessOutput> = List(count(max)) {
        val output=requireNotNull(itemOutput());val chance=buffer.readFloat().toDouble()
        ProcessOutput(output,chance)
    }
    fun lazyOutputs(max: Int = 16): List<ProcessOutput> = List(count(max)) { itemOutput() }.mapNotNull { it?.let(::ProcessOutput) }
    fun shaped(): ShapedRecipe {
        val group=text();val category=category();val width=count(3);val height=count(3);require(width>0 && height>0)
        val inputs=Array(width*height) { ingredient() };val output=itemOutput();val notification=flag()
        return ShapedRecipe(width,height,group,category,inputs,output?.stack,notification)
    }
    fun shapeless(): ShapelessRecipe {
        val group=text();val category=category();val inputs=Array(count(9)) { ingredient() }
        return ShapelessRecipe(group,category,inputs,itemOutput()?.stack)
    }
    private fun category() = RecipeCategories.VALUES.getOrNull(buffer.readVarInt()) ?: throw IllegalArgumentException("Unknown crafting category.")
    fun process(type: ResourceLocation,inputs: List<ProcessInput>,outputs: List<ProcessOutput>,duration: Int? = null,energy: ProcessEnergy? = null) =
        ProcessingRecipe(type,listOf(ProcessConversion(inputs,outputs)),durationTicks=duration,energyRequired=energy)
}
