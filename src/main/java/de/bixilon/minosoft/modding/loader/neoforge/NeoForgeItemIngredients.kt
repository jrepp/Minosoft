/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.assets.datapack.SnbtParser
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.ItemStackUtil
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.ExternalIngredientDecoders
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.ItemNbtCondition

/** NeoForge's -1 item-ingredient marker selects an NBT codec instead of expanded stacks. */
object NeoForgeItemIngredients {
    fun register(owner: String): AutoCloseable = ExternalIngredientDecoders.registry.register(owner) { type, buffer ->
        if (type.toString() != "minecraft:item" || buffer.session.version.name != "1.20.4") null else read(buffer)
    }

    fun read(buffer: PlayInByteBuffer): Ingredient {
        val count = buffer.readVarInt()
        if (count != -1) {
            require(count in 0..4096) { "Invalid item ingredient count." }
            return Ingredient(Array(count) { buffer.readItemStack { BoundedNetworkNbt.read(buffer) } })
        }
        val start=buffer.offset
        val raw = BoundedNetworkNbt.read(buffer) as? Map<*, *> ?: throw IllegalArgumentException("Expected an ingredient compound.")
        if(raw["type"]!="neoforge:nbt") {
            val name=raw["type"] as? String ?: throw IllegalArgumentException("Missing custom ingredient type.")
            require(name.length<=256 && name.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")) && name!="minecraft:item") { "Invalid custom ingredient type." }
            val end=buffer.offset
            buffer.offset=start
            val result=ExternalIngredientDecoders.registry.decode(ResourceLocation.of(name),buffer)
                ?: throw IllegalArgumentException("Unsupported custom ingredient type: $name")
            require(buffer.offset==end) { "Custom ingredient decoder did not consume its bounded NBT record." }
            return result
        }
        require(raw.keys.all { it in setOf("type", "item", "items", "tag", "neoforge:attachments", "strict") }) { "Unsupported custom ingredient field." }
        val items = when {
            raw.containsKey("item") -> listOf(raw["item"])
            else -> raw["items"] as? List<*> ?: throw IllegalArgumentException("Expected ingredient items.")
        }
        require(items.size in 1..4096 && !(raw.containsKey("item") && raw.containsKey("items"))) { "Invalid custom ingredient items." }
        val tag = compound(raw["tag"])
        val attachments = compound(raw["neoforge:attachments"])
        val strict = when (val value = raw["strict"]) {
            null -> false
            is Byte -> { require(value == 0.toByte() || value == 1.toByte()); value == 1.toByte() }
            else -> throw IllegalArgumentException("Invalid NBT ingredient strict flag.")
        }
        require(strict || tag != null || attachments != null) { "Partial ingredient has no NBT condition." }
        val stacks = items.map { name ->
            require(name is String && name.length <= 256) { "Invalid ingredient item name." }
            val item = requireNotNull(buffer.session.registries.item[ResourceLocation.of(name)]) { "Unknown ingredient item: $name" }
            requireNotNull(ItemStackUtil.of(item, 1, buffer.session, tag?.toMutableMap()))
        }.toTypedArray<ItemStack?>()
        return Ingredient(stacks, ItemNbtCondition(tag, attachments, strict))
    }

    private fun compound(value: Any?): Map<String, Any>? = when (value) {
        null -> null
        is String -> SnbtParser.compound(value)
        is Map<*, *> -> value.entries.associate { (key, item) ->
            require(key is String && item != null) { "Invalid ingredient NBT compound." }
            key to item
        }
        else -> throw IllegalArgumentException("Invalid ingredient NBT value.")
    }
}
