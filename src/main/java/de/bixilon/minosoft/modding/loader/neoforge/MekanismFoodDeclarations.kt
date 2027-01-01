/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.recipes.ItemNbtCondition
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.processing.*
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.math.BigDecimal
import java.util.Collections
import java.util.WeakHashMap
import java.lang.ref.WeakReference

/** Source-generated default-stack food descriptions, never inferred from client food tables. */
class MekanismFoodDeclarations private constructor(val durationTicks: Int,val joulesPerTick: BigDecimal,val foods: List<Food>) {
    data class Food(val item: ResourceLocation,val fluid: ResourceLocation,val amount: Int)
    private val cache=Collections.synchronizedMap(WeakHashMap<PlaySession,WeakReference<Map<ResourceLocation,Recipe>>>())
    fun recipes(session: PlaySession): Map<ResourceLocation,Recipe> {
        synchronized(cache){cache[session]?.get()?.let {return it}}
        val recipes=foods.associate { food ->
            val item=requireNotNull(session.registries.item[food.item]) {"Source food item is not loaded"}
            val input=ProcessInput.Items(listOf(ItemStack(item)),1,ItemNbtCondition(emptyMap(),emptyMap(),true))
            val output=ProcessOutput(ProcessProduct.Resource(ResourceLocation.of("minecraft:fluid"),food.fluid,food.amount.toLong()))
            ResourceLocation.of("mekanism:nutritional_liquification/${food.item.namespace}/${food.item.path}") to ProcessingRecipe(ResourceLocation.of("mekanism:nutritional_liquification"),listOf(ProcessConversion(listOf(input),listOf(output))),durationTicks,ProcessEnergy(ProcessEnergy.JOULE,joulesPerTick.multiply(BigDecimal(durationTicks))))
        }
        val result=Collections.unmodifiableMap<ResourceLocation,Recipe>(recipes);synchronized(cache){cache[session]=WeakReference(result)};return result
    }
    companion object {
        fun decode(bytes: ByteArray,catalog: RemoteRegistryCatalog): MekanismFoodDeclarations {
            require(bytes.size in 46..1024*1024)
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                fun text(max: Int): String {val length=input.readUnsignedShort();require(length in 1..max && length<=input.available());val raw=input.readNBytes(length);require(raw.all {it.toInt() in 32..126});return String(raw,Charsets.US_ASCII)}
                fun id(): ResourceLocation {val raw=text(256);require(raw.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")));return ResourceLocation.of(raw)}
                require(input.readInt()==1);val hash=input.readNBytes(32);require(hash.size==32 && java.util.HexFormat.of().formatHex(hash)==catalog.fingerprint)
                val ticks=input.readInt();require(ticks in 1..1000000)
                val rate=text(48);require(rate.matches(Regex("[0-9]{1,28}(\\.[0-9]{1,4})?")));val energy=BigDecimal(rate);require(energy.signum()>=0 && energy.multiply(BigDecimal(ticks)).precision()<=32)
                val count=input.readInt();require(count in 0..4096);val foods=ArrayList<Food>(count);val seen=hashSetOf<ResourceLocation>()
                repeat(count) {val item=id();val fluid=id();val amount=input.readInt();require(item.toString() in catalog.registries.getValue("minecraft:item") && fluid.toString() in catalog.registries.getValue("minecraft:fluid") && amount in 1..10000 && seen.add(item));foods+=Food(item,fluid,amount)}
                require(input.available()==0);return MekanismFoodDeclarations(ticks,energy,java.util.List.copyOf(foods))
            }
        }
    }
}
