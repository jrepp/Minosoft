/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.recipes.ContainedResourceCondition
import de.bixilon.minosoft.recipes.ExactRecipeNbt
import de.bixilon.minosoft.recipes.ExternalIngredientDecoders
import de.bixilon.minosoft.recipes.Ingredient

/** Exact IE 11.7.0-184 fluid-stack ingredient codec; native eligibility retains fluid/NBT constraints. */
object ImmersiveEngineeringIngredients {
    val TYPE=ResourceLocation.of("immersiveengineering:fluid_stack")
    val FLUID=ResourceLocation.of("minecraft:fluid")
    val MILLIBUCKET=ResourceLocation.of("minosoft:millibucket")
    fun register(owner: String): AutoCloseable = ExternalIngredientDecoders.registry.register(owner) { type,buffer ->
        if(type!=TYPE) null else {
            require(buffer.session.version.name=="1.20.4")
            val raw=BoundedNetworkNbt.read(buffer) as? Map<*,*> ?: throw IllegalArgumentException("Expected fluid ingredient compound.")
            require(raw["type"]==TYPE.toString() && raw.keys==setOf("type","value")) { "Unsupported fluid ingredient fields." }
            val declaration=raw["value"] as? Map<*,*> ?: throw IllegalArgumentException("Expected fluid ingredient value.")
            Ingredient(emptyArray(),containedResource=condition(declaration))
        }
    }
    internal fun condition(declaration: Map<*,*>): ContainedResourceCondition {
        require(declaration.keys.all { it in setOf("tag","fluids","amount","nbt") }) { "Unsupported fluid ingredient value fields." }
        require(declaration.containsKey("tag") xor declaration.containsKey("fluids")) { "Expected exactly one fluid selector." }
        fun id(value: Any?): ResourceLocation {
            require(value is String && value.length in 3..256 && value.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
            return ResourceLocation.of(value)
        }
        val tag=declaration["tag"]?.let(::id)
        val fluids=if(tag!=null) emptySet() else {
            val values=declaration["fluids"] as? List<*> ?: throw IllegalArgumentException("Expected fluid IDs.")
            require(values.size<=4096)
            values.map(::id).toSet().also { require(it.size==values.size) { "Duplicate fluid identity." } }
        }
        val amount=declaration["amount"] as? Int ?: throw IllegalArgumentException("Expected integer fluid amount.")
        val nbt=declaration["nbt"]?.let { value ->
            require(value is Map<*,*>) { "Expected fluid NBT compound." }
            ExactRecipeNbt(value.entries.associate { (key,child) -> require(key is String && child!=null);key to child })
        }
        return ContainedResourceCondition(FLUID,MILLIBUCKET,fluids,tag,amount.toLong(),nbt)
    }
}
