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

package de.bixilon.minosoft.recipes

import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/**
 * The ids of the recipe serializers, the network uses them instead of the names since 1.20.5.
 */
object RecipeSerializerIds {
    private val V_1_21_1 = arrayOf(
        "crafting_shaped", "crafting_shapeless", "crafting_special_armordye", "crafting_special_bookcloning",
        "crafting_special_mapcloning", "crafting_special_mapextending", "crafting_special_firework_rocket", "crafting_special_firework_star",
        "crafting_special_firework_star_fade", "crafting_special_tippedarrow", "crafting_special_bannerduplicate", "crafting_special_shielddecoration",
        "crafting_special_shulkerboxcoloring", "crafting_special_suspiciousstew", "crafting_special_repairitem", "smelting",
        "blasting", "smoking", "campfire_cooking", "stonecutting",
        "smithing_transform", "smithing_trim", "crafting_decorated_pot",
    ).map { minecraft(it) }

    /** Servers with mods have sent the names of all ids before. */
    operator fun get(id: Int, names: Map<Int, ResourceLocation>? = null): ResourceLocation = names?.get(id) ?: V_1_21_1.getOrNull(id) ?: throw IllegalArgumentException("Unknown recipe serializer: $id")
}
