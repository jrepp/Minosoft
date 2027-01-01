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

import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/**
 * The types in the order of their network ids (1.21.1).
 * They have no length on the network, so every one must be understood to find the next.
 */
enum class ItemComponentTypes(val skip: PlayInByteBuffer.() -> Unit) {
    CUSTOM_DATA({ readNBT() }),
    MAX_STACK_SIZE({ readVarInt() }),
    MAX_DAMAGE({ readVarInt() }),
    DAMAGE({ readVarInt() }),
    UNBREAKABLE({ readBoolean() }),
    CUSTOM_NAME({ readNBT() }),
    ITEM_NAME({ readNBT() }),
    LORE({ list { readNBT() } }),
    RARITY({ readVarInt() }),
    ENCHANTMENTS({ enchantments() }),
    CAN_PLACE_ON({ blockPredicates() }),
    CAN_BREAK({ blockPredicates() }),
    ATTRIBUTE_MODIFIERS({
        list { readVarInt(); readResourceLocation(); readDouble(); readVarInt(); readVarInt() }
        readBoolean()
    }),
    CUSTOM_MODEL_DATA({ readVarInt() }),
    HIDE_ADDITIONAL_TOOLTIP({ }),
    HIDE_TOOLTIP({ }),
    REPAIR_COST({ readVarInt() }),
    CREATIVE_SLOT_LOCK({ }),
    ENCHANTMENT_GLINT_OVERRIDE({ readBoolean() }),
    INTANGIBLE_PROJECTILE({ readNBT() }),
    FOOD({
        readVarInt(); readFloat(); readBoolean(); readFloat()
        optional { readItemStack() }
        list { effect(); readFloat() }
    }),
    FIRE_RESISTANT({ }),
    TOOL({
        list { skipHolderSet(); optional { readFloat() }; optional { readBoolean() } }
        readFloat(); readVarInt()
    }),
    STORED_ENCHANTMENTS({ enchantments() }),
    DYED_COLOR({ readInt(); readBoolean() }),
    MAP_COLOR({ readInt() }),
    MAP_ID({ readVarInt() }),
    MAP_DECORATIONS({ readNBT() }),
    MAP_POST_PROCESSING({ readVarInt() }),
    CHARGED_PROJECTILES({ list { readItemStack() } }),
    BUNDLE_CONTENTS({ list { readItemStack() } }),
    POTION_CONTENTS({ optional { readVarInt() }; optional { readInt() }; list { effect() } }),
    SUSPICIOUS_STEW_EFFECTS({ list { readVarInt(); readVarInt() } }),
    WRITABLE_BOOK_CONTENT({ list { readString(); optional { readString() } } }),
    WRITTEN_BOOK_CONTENT({
        readString(); optional { readString() }
        readString(); readVarInt()
        list { readNBT(); optional { readNBT() } }
        readBoolean()
    }),
    TRIM({
        holder { readString(); readVarInt(); readFloat(); list { readVarInt(); readString() }; readNBT() }
        holder { readResourceLocation(); readVarInt(); readNBT(); readBoolean() }
        readBoolean()
    }),
    DEBUG_STICK_STATE({ readNBT() }),
    ENTITY_DATA({ readNBT() }),
    BUCKET_ENTITY_DATA({ readNBT() }),
    BLOCK_ENTITY_DATA({ readNBT() }),
    INSTRUMENT({ holder { readSound(); readVarInt(); readFloat() } }),
    OMINOUS_BOTTLE_AMPLIFIER({ readVarInt() }),
    JUKEBOX_PLAYABLE({
        if (readBoolean()) {
            holder { readSound(); readNBT(); readFloat(); readVarInt() }
        } else {
            readResourceLocation()
        }
        readBoolean()
    }),
    RECIPES({ readNBT() }),
    LODESTONE_TRACKER({ optional { readResourceLocation(); readBlockPosition() }; readBoolean() }),
    FIREWORK_EXPLOSION({ fireworkExplosion() }),
    FIREWORKS({ readVarInt(); list { fireworkExplosion() } }),
    PROFILE({
        optional { readString() }
        optional { readUUID() }
        list { readString(); readString(); optional { readString() } }
    }),
    NOTE_BLOCK_SOUND({ readResourceLocation() }),
    BANNER_PATTERNS({ list { holder { readResourceLocation(); readString() }; readVarInt() } }),
    BASE_COLOR({ readVarInt() }),
    POT_DECORATIONS({ list { readVarInt() } }),
    CONTAINER({ list { readItemStack() } }),
    BLOCK_STATE({ list { readString(); readString() } }),
    BEES({ list { readNBT(); readVarInt(); readVarInt() } }),
    LOCK({ readNBT() }),
    CONTAINER_LOOT({ readNBT() }),
    ;

    companion object {
        private val VALUES = values()

        operator fun get(id: Int) = VALUES.getOrNull(id) ?: throw IllegalArgumentException("Unknown item component: $id")

        private inline fun PlayInByteBuffer.list(entry: () -> Unit) {
            val count = readVarInt()
            require(count in 0..65_536) { "Invalid list size: $count" }
            for (i in 0 until count) entry()
        }

        private inline fun PlayInByteBuffer.optional(value: () -> Unit) {
            if (readBoolean()) value()
        }

        /** The id in a registry, or 0 and then the value itself */
        private inline fun PlayInByteBuffer.holder(direct: () -> Unit) {
            if (readVarInt() == 0) direct()
        }

        /** The name of a tag or a list of ids */
        fun PlayInByteBuffer.skipHolderSet() {
            val size = readVarInt()
            if (size == 0) {
                readResourceLocation()
                return
            }
            for (i in 0 until size - 1) readVarInt()
        }

        private fun PlayInByteBuffer.enchantments() {
            list { readVarInt(); readVarInt() }
            readBoolean()
        }

        private fun PlayInByteBuffer.blockPredicates() {
            list {
                optional { skipHolderSet() }
                optional {
                    list {
                        readString()
                        if (readBoolean()) {
                            readString()
                        } else {
                            optional { readString() }
                            optional { readString() }
                        }
                    }
                }
                optional { readNBT() }
            }
            readBoolean()
        }

        private fun PlayInByteBuffer.effect() {
            readVarInt()
            do {
                readVarInt(); readVarInt()
                readBoolean(); readBoolean(); readBoolean()
            } while (readBoolean()) // another one that is hidden by it
        }

        private fun PlayInByteBuffer.fireworkExplosion() {
            readVarInt()
            list { readInt() }
            list { readInt() }
            readBoolean(); readBoolean()
        }
    }
}
