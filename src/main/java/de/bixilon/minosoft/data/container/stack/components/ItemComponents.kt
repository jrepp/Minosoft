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
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.Namespaces
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.DurableItem
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer

/**
 * The components (since 1.20.5) that differ from the default ones of the item.
 *
 * Everything that the client works with is in the other properties of the stack, things without an own property are in the
 * nbt with the name they had before. The data of the server is kept: a stack that goes back to it only differs in what the client changed.
 */
class ItemComponents private constructor(
    private val added: Map<ItemComponentTypes, ByteArray>,
    private val removed: Set<ItemComponentTypes>,
    private val decoded: ItemStack?,
    private val customData: JsonObject,
    /** Components of mods by their name */
    val external: Map<ResourceLocation, ExternalItemComponents.Component> = emptyMap(),
    private val removedExternal: Map<ResourceLocation, Int> = emptyMap(),
) {
    operator fun contains(type: ItemComponentTypes) = type in added

    override fun hashCode() = removed.hashCode() + external.hashCode() + removedExternal.hashCode() + added.entries.sumOf { (type, data) -> if (type in PROPERTIES) 0 else type.hashCode() xor data.contentHashCode() }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ItemComponents || removed != other.removed || external != other.external || removedExternal != other.removedExternal) return false
        return ItemComponentTypes.entries.all { it in PROPERTIES || added[it].contentEquals(other.added[it]) }
    }

    override fun toString() = "ItemComponents(added=${added.keys + external.keys}, removed=${removed + removedExternal.keys})"


    private fun write(buffer: PlayOutByteBuffer, stack: ItemStack) {
        val same = decoded?.item == stack.item
        val original = if (same) decoded else ItemStack(stack.item)
        val added = if (same) LinkedHashMap(this.added) else linkedMapOf()
        val removed = if (same) LinkedHashSet(this.removed) else linkedSetOf()

        fun <T> update(type: ItemComponentTypes, before: T, now: T, default: T, write: PlayOutByteBuffer.() -> Unit) {
            if (before == now) return
            if (now == default) {
                added -= type
                return
            }
            removed -= type
            added[type] = PlayOutByteBuffer(buffer.session).apply(write).toArray()
        }

        val display = stack.display
        update(ItemComponentTypes.CUSTOM_NAME, original.display.displayName, display.displayName, null) { writeNBT(display.displayName!!.toNbt()) }
        update(ItemComponentTypes.LORE, original.display.lore, display.lore, emptyList()) { writeArray(display.lore) { writeNBT(it.toNbt()) } }
        update(ItemComponentTypes.DYED_COLOR, original.display.dyeColor, display.dyeColor, null) { writeInt(display.dyeColor!!.rgb); writeBoolean(true) }

        val max = (stack.item as? DurableItem)?.maxDurability ?: 0
        update(ItemComponentTypes.DAMAGE, original.durability?.durability ?: max, stack.durability?.durability ?: max, max) { writeVarInt((max - stack.durability!!.durability).coerceAtLeast(0)) }
        update(ItemComponentTypes.UNBREAKABLE, original.durability?.unbreakable ?: false, stack.durability?.unbreakable ?: false, false) { writeBoolean(true) }

        val enchanting = stack.enchanting
        update(ItemComponentTypes.ENCHANTMENTS, original.enchanting.enchantments, enchanting.enchantments, emptyMap()) {
            writeArray(enchanting.enchantments.entries) { writeVarInt(session.registries.enchantment.getId(it.key)); writeVarInt(it.value) }
            writeBoolean(true)
        }
        update(ItemComponentTypes.REPAIR_COST, original.enchanting.repairCost, enchanting.repairCost, 0) { writeVarInt(enchanting.repairCost) }

        if (original.nbt != stack.nbt) {
            // names of other components are only for the client
            val data = stack.nbt.nbt.filter { (key, value) -> key in customData || original.nbt.nbt[key] != value }
            update(ItemComponentTypes.CUSTOM_DATA, null, data, emptyMap()) { writeNBT(data) }
        }

        val external = if (same) external else emptyMap()
        val removedExternal = if (same) removedExternal else emptyMap()
        buffer.writeVarInt(added.size + external.size)
        buffer.writeVarInt(removed.size + removedExternal.size)
        for ((type, data) in added) {
            buffer.writeVarInt(type.ordinal)
            buffer.writeBareByteArray(data)
        }
        for (component in external.values) {
            buffer.writeVarInt(component.id)
            buffer.writeBareByteArray(component.data)
        }
        for (type in removed) {
            buffer.writeVarInt(type.ordinal)
        }
        for (id in removedExternal.values) buffer.writeVarInt(id)
    }

    companion object {
        val EMPTY = ItemComponents(emptyMap(), emptySet(), null, emptyMap())

        /** Types that are completely represented by a property of the stack */
        private val PROPERTIES = setOf(
            ItemComponentTypes.CUSTOM_DATA,
            ItemComponentTypes.DAMAGE, ItemComponentTypes.UNBREAKABLE,
            ItemComponentTypes.CUSTOM_NAME, ItemComponentTypes.ITEM_NAME, ItemComponentTypes.LORE, ItemComponentTypes.DYED_COLOR,
            ItemComponentTypes.ENCHANTMENTS, ItemComponentTypes.REPAIR_COST,
        )

        fun write(buffer: PlayOutByteBuffer, stack: ItemStack) = stack.components.write(buffer, stack)

        fun read(buffer: PlayInByteBuffer, item: Item, count: Int, added: Int, removed: Int): ItemStack {
            if (added == 0 && removed == 0) return ItemStack(item, count)
            require(added in 0..MAX_COMPONENTS && removed in 0..MAX_COMPONENTS) { "Invalid component count: $added, $removed" }

            val components: MutableMap<ItemComponentTypes, ByteArray> = LinkedHashMap()
            val external: MutableMap<ResourceLocation, ExternalItemComponents.Component> = LinkedHashMap()
            val names = buffer.session.registries.remoteRegistryIds?.resources?.get(ExternalItemComponents.COMPONENTS)
            /** The name if the type belongs to a mod. Those come after the ones of the game. */
            fun mod(id: Int) = names?.get(id)?.takeIf { it.namespace != Namespaces.MINECRAFT }

            for (i in 0 until added) {
                val id = buffer.readVarInt()
                val start = buffer.offset
                val name = mod(id)
                val value = if (name == null) ItemComponentTypes[id].skip(buffer) else ExternalItemComponents.registry.decode(name, buffer) ?: throw IllegalArgumentException("Unsupported item component: $name")
                val length = buffer.offset - start
                buffer.offset = start
                val data = buffer.readByteArray(length)
                if (name == null) components[ItemComponentTypes[id]] = data else external[name] = ExternalItemComponents.Component(id, data, value)
            }
            val without: MutableSet<ItemComponentTypes> = LinkedHashSet()
            val withoutExternal: MutableMap<ResourceLocation, Int> = LinkedHashMap()
            for (i in 0 until removed) {
                val id = buffer.readVarInt()
                val name = mod(id)
                if (name == null) without += ItemComponentTypes[id] else withoutExternal[name] = id
            }
            return ItemComponentDecoder(components, buffer.session).decode(item, count) { stack, data -> ItemComponents(components, without, stack, data, external, withoutExternal) }
        }

        private const val MAX_COMPONENTS = 1024
    }
}
