/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.minosoft.data.container.stack.ItemStack

data class Ingredient @JvmOverloads constructor(val stacks: Array<ItemStack?>, val nbtCondition: ItemNbtCondition? = null, val containedResource: ContainedResourceCondition? = null) {

    override fun equals(other: Any?) = when {
        other !is Ingredient -> false
        else -> stacks.contentEquals(other.stacks) && nbtCondition == other.nbtCondition && containedResource == other.containedResource
    }

    override fun hashCode(): Int {
        return 31 * (31 * stacks.contentHashCode() + (nbtCondition?.hashCode() ?: 0)) + (containedResource?.hashCode() ?: 0)
    }
}
