/*
 * Minosoft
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

package de.bixilon.minosoft.gui.rendering.tint.tints.item

import de.bixilon.minosoft.data.colors.DyeColors
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.registries.item.items.dye.DyeableItem
import de.bixilon.minosoft.data.registries.item.items.pixlyzer.SpawnEggItem
import de.bixilon.minosoft.data.registries.item.items.potion.AbstractPotionItem
import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.gui.rendering.tint.TintProvider
import de.bixilon.minosoft.gui.rendering.tint.tints.StaticTintProvider
import de.bixilon.minosoft.gui.rendering.tint.tints.item.BannerTint.cloth

/** Items that are colored by what they are or contain, and not like their block. */
class ItemTints(registries: Registries) {
    private val potion = PotionTint(registries)
    private val banners = DyeColors.VALUES.associate { minecraft("${it.name.lowercase()}_banner") to StaticTintProvider(it.cloth) }
    private val providers: Map<Item, TintProvider> = buildMap {
        for (item in registries.item) create(item)?.let { put(item, it) }
    }

    operator fun get(item: Item): TintProvider? = providers[item]

    private fun create(item: Item): TintProvider? = when {
        item is AbstractPotionItem || item.identifier == TIPPED_ARROW -> potion
        item is DyeableItem || item.identifier == HORSE_ARMOR -> LeatherTint
        item is SpawnEggItem -> SpawnEggTint(item.color1 ?: return null, item.color2 ?: return null)
        else -> banners[item.identifier]
    }

    private companion object {
        val TIPPED_ARROW = minecraft("tipped_arrow")
        val HORSE_ARMOR = minecraft("leather_horse_armor")
    }
}
