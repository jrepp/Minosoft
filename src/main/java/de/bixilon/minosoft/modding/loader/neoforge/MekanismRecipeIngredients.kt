/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.NetworkVarLong
import de.bixilon.minosoft.recipes.processing.ProcessInput
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import java.math.BigDecimal

/** Original implementation of the pinned upstream ingredient/stack wire schemas. */
internal class MekanismRecipeIngredients(private val registries: Map<String, Map<Int, ResourceLocation>>, private val buffer: PlayInByteBuffer) {
    private var nodes = 0

    private fun node(depth: Int) {
        require(depth <= 16 && ++nodes <= 4096) { "Recipe ingredient complexity exceeds its budget." }
    }

    private fun count(max: Int): Int = buffer.readVarInt().also { require(it in 1..max) { "Invalid ingredient alternative count: $it" } }
    private fun positiveInt(): Int = buffer.readVarInt().also { require(it > 0) { "Ingredient amount must be positive." } }
    private fun positiveLong(): Long = NetworkVarLong.read(buffer).also { require(it > 0) { "Chemical amount must be positive." } }
    private fun id(registry: String): ResourceLocation {
        val raw = buffer.readVarInt()
        return requireNotNull(registries[registry]?.get(raw)) { "Unknown $registry resource ID: $raw" }
    }

    fun chemicalType(): String = listOf("mekanism:gas", "mekanism:infuse_type", "mekanism:pigment", "mekanism:slurry").getOrNull(buffer.readVarInt())
        ?: throw IllegalArgumentException("Unknown chemical type.")

    fun item(depth: Int = 0): ProcessInput {
        node(depth)
        return when (val kind = buffer.readVarInt()) {
            0 -> {
                val ingredient = NeoForgeItemIngredients.read(buffer)
                ProcessInput.Items(ingredient.stacks.map { requireNotNull(it) { "Empty item ingredient choice." } }, positiveInt(), ingredient.nbtCondition, ingredient.containedResource)
            }
            1 -> ProcessInput.AnyOf(List(count(256)) { item(depth + 1) })
            else -> throw IllegalArgumentException("Unknown item ingredient type: $kind")
        }
    }

    fun chemical(registry: String, depth: Int = 0): ProcessInput {
        node(depth)
        return when (val kind = buffer.readVarInt()) {
            0 -> {
                val stack = requireNotNull(chemicalStack(registry)) { "Empty chemical ingredient." }
                ProcessInput.Resource(stack.registry, stack.id, stack.amount)
            }
            1 -> ProcessInput.Resource(ResourceLocation.of(registry), buffer.readResourceLocation(), positiveLong(), tag = true)
            2 -> ProcessInput.AnyOf(List(count(256)) { chemical(registry, depth + 1) })
            else -> throw IllegalArgumentException("Unknown chemical ingredient type: $kind")
        }
    }

    fun fluid(depth: Int = 0): ProcessInput {
        node(depth)
        return when (val kind = buffer.readVarInt()) {
            0 -> {
                val stack = requireNotNull(fluidStack()) { "Empty fluid ingredient." }
                ProcessInput.Resource(stack.registry, stack.id, stack.amount, nbt = stack.nbt)
            }
            1 -> ProcessInput.Resource(ResourceLocation.of("minecraft:fluid"), buffer.readResourceLocation(), positiveInt().toLong(), tag = true)
            2 -> ProcessInput.AnyOf(List(count(256)) { fluid(depth + 1) })
            else -> throw IllegalArgumentException("Unknown fluid ingredient type: $kind")
        }
    }

    fun chemicalStack(registry: String): ProcessProduct.Resource? {
        val id = id(registry)
        if (id == ResourceLocation.of("mekanism:empty")) return null
        return ProcessProduct.Resource(ResourceLocation.of(registry), id, positiveLong())
    }

    fun fluidStack(): ProcessProduct.Resource? {
        val id = id("minecraft:fluid")
        val amount = buffer.readVarInt()
        val nbt = BoundedNetworkNbt.read(buffer)
        if (id == ResourceLocation.of("minecraft:empty")) {
            require(amount == 0) { "Nonempty amount for empty fluid." }
            return null
        }
        return ProcessProduct.Resource(ResourceLocation.of("minecraft:fluid"), id, amount.toLong(), nbt)
    }

    fun itemStack(): ProcessProduct.Item? = buffer.readItemStack { BoundedNetworkNbt.read(buffer) }?.let { ProcessProduct.Item(it) }

    fun boxedChemical(): ProcessProduct.Resource? = if (buffer.readBoolean()) chemicalStack(chemicalType()) else null

    fun decimal(): BigDecimal = MekanismFloatingLongCodec.read(buffer)
}
