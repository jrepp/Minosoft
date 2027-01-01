/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.data.container.stack.components

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.DisplayProperty
import de.bixilon.minosoft.data.container.stack.properties.DurabilityProperty
import de.bixilon.minosoft.data.container.stack.properties.EnchantingProperty
import de.bixilon.minosoft.data.container.stack.properties.HideProperty
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.registries.enchantment.Enchantment
import de.bixilon.minosoft.data.registries.item.items.DurableItem
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.text.formatting.color.RGBColor.Companion.rgb
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/**
 * Translates components to the properties of a stack.
 */
class ItemComponentDecoder(
    private val components: Map<ItemComponentTypes, ByteArray>,
    private val session: PlaySession,
) {
    private fun <T> get(type: ItemComponentTypes, read: PlayInByteBuffer.() -> T): T? {
        return components[type]?.let { PlayInByteBuffer(it, session).read() }
    }

    fun decode(item: Item, count: Int, components: (ItemStack, JsonObject) -> ItemComponents): ItemStack {
        val customData = get(ItemComponentTypes.CUSTOM_DATA) { readNBT() }?.toJsonObject() ?: emptyMap()
        val nbt = legacyNbt() + customData
        val stack = ItemStack(
            item = item,
            count = count,
            display = display(),
            durability = durability(item),
            enchanting = enchanting(),
            hide = hide(),
            nbt = if (nbt.isEmpty()) NbtProperty.DEFAULT else NbtProperty(nbt),
        )
        return stack.copy(components = components(stack, customData))
    }

    private fun display(): DisplayProperty {
        val name = get(ItemComponentTypes.CUSTOM_NAME) { readNbtChatComponent() } ?: get(ItemComponentTypes.ITEM_NAME) { readNbtChatComponent() }
        val lore = get(ItemComponentTypes.LORE) { readArray { readNbtChatComponent() }.toList() } ?: emptyList()
        val color = get(ItemComponentTypes.DYED_COLOR) { (readInt() and 0xFFFFFF).rgb() }
        if (name == null && lore.isEmpty() && color == null) return DisplayProperty.DEFAULT
        return DisplayProperty(name, lore, color)
    }

    private fun durability(item: Item): DurabilityProperty? {
        if (item !is DurableItem || item.maxDurability <= 0) return null
        val damage = get(ItemComponentTypes.DAMAGE) { readVarInt() }
        val unbreakable = ItemComponentTypes.UNBREAKABLE in components
        if (damage == null && !unbreakable) return null
        return DurabilityProperty((item.maxDurability - (damage ?: 0)).coerceAtLeast(1), unbreakable)
    }

    private fun enchanting(): EnchantingProperty {
        val enchantments: MutableMap<Enchantment, Int> = LinkedHashMap()
        val unresolved: MutableList<JsonObject> = mutableListOf()
        get(ItemComponentTypes.ENCHANTMENTS) {
            for (i in 0 until readVarInt()) {
                val id = readVarInt()
                val level = readVarInt()
                val enchantment = session.registries.enchantment.getOrNull(id)
                if (enchantment == null) unresolved += mapOf("id" to id, "lvl" to level) else enchantments[enchantment] = level
            }
        }
        if (get(ItemComponentTypes.ENCHANTMENT_GLINT_OVERRIDE) { readBoolean() } == true) unresolved += emptyMap<String, Any>()
        val repairCost = get(ItemComponentTypes.REPAIR_COST) { readVarInt() } ?: 0
        if (enchantments.isEmpty() && unresolved.isEmpty() && repairCost == 0) return EnchantingProperty.DEFAULT
        return EnchantingProperty(enchantments, repairCost, unresolved)
    }

    private fun hide(): HideProperty {
        var flags = 0
        // all of them end with the flag that says whether it is shown
        for ((bit, type) in TOOLTIP_FLAGS.withIndex()) {
            if (components[type]?.lastOrNull()?.toInt() == 0) flags = flags or (1 shl bit)
        }
        if (ItemComponentTypes.HIDE_ADDITIONAL_TOOLTIP in components) flags = flags or (1 shl 5)
        if (components[ItemComponentTypes.DYED_COLOR]?.last()?.toInt() == 0) flags = flags or (1 shl 6)
        if (ItemComponentTypes.HIDE_TOOLTIP in components) flags = 0x7F
        return if (flags == 0) HideProperty.DEFAULT else HideProperty(flags)
    }

    private fun legacyNbt(): JsonObject {
        val nbt: MutableMap<String, Any> = mutableMapOf()
        get(ItemComponentTypes.CUSTOM_MODEL_DATA) { readVarInt() }?.let { nbt["CustomModelData"] = it }
        get(ItemComponentTypes.CHARGED_PROJECTILES) { readStacks() }?.let {
            nbt["Charged"] = it.isNotEmpty()
            nbt["ChargedProjectiles"] = it
        }
        get(ItemComponentTypes.BUNDLE_CONTENTS) { readStacks() }?.let { nbt["Items"] = it }
        get(ItemComponentTypes.BLOCK_STATE) { readMap(key = { readString() }, value = { readString() }) }?.let { nbt["BlockStateTag"] = it }
        get(ItemComponentTypes.LODESTONE_TRACKER) { if (readBoolean()) Pair(readResourceLocation(), readBlockPosition()) else null }?.let { (dimension, position) ->
            nbt["LodestoneDimension"] = dimension.toString()
            nbt["LodestonePos"] = mapOf("X" to position.x, "Y" to position.y, "Z" to position.z)
        }
        get(ItemComponentTypes.POTION_CONTENTS) { readPotion() }?.let { nbt += it }
        get(ItemComponentTypes.TRIM) { readTrim() }?.let { nbt["Trim"] = it }
        return nbt
    }

    private fun PlayInByteBuffer.readStacks(): List<JsonObject> = readArray { readItemStack() }.filterNotNull().map {
        mapOf("id" to it.item.identifier.toString(), "Count" to it.count, "tag" to it.nbt.nbt)
    }

    private fun PlayInByteBuffer.readPotion(): JsonObject {
        val nbt: MutableMap<String, Any> = mutableMapOf()
        if (readBoolean()) session.registries.potion.getOrNull(readVarInt())?.let { nbt["Potion"] = it.identifier.toString() }
        if (readBoolean()) nbt["CustomPotionColor"] = readInt()
        val effects = readArray { readEffect() }.filterNotNull()
        if (effects.isNotEmpty()) nbt["custom_potion_effects"] = effects
        return nbt
    }

    private fun PlayInByteBuffer.readEffect(): JsonObject? {
        val type = session.registries.statusEffect.getOrNull(readVarInt())
        var effect: JsonObject? = null
        do {
            val amplifier = readVarInt()
            val duration = readVarInt()
            val ambient = readBoolean()
            val particles = readBoolean()
            val icon = readBoolean()
            if (effect == null && type != null) {
                effect = mapOf("id" to type.identifier.toString(), "amplifier" to amplifier, "duration" to duration, "ambient" to ambient, "show_particles" to particles, "show_icon" to icon)
            }
        } while (readBoolean()) // weaker ones that are hidden by it
        return effect
    }

    private fun PlayInByteBuffer.readTrim(): JsonObject? {
        // ones that are sent directly have no name
        val material = session.registries.trimMaterial.getOrNull(readVarInt() - 1) ?: return null
        val pattern = session.registries.trimPattern.getOrNull(readVarInt() - 1) ?: return null
        return mapOf("material" to material.identifier.toString(), "pattern" to pattern.identifier.toString())
    }

    private companion object {
        /** In the order of the bits in [HideProperty] */
        val TOOLTIP_FLAGS = arrayOf(
            ItemComponentTypes.ENCHANTMENTS,
            ItemComponentTypes.ATTRIBUTE_MODIFIERS,
            ItemComponentTypes.UNBREAKABLE,
            ItemComponentTypes.CAN_BREAK,
            ItemComponentTypes.CAN_PLACE_ON,
        )
    }
}
