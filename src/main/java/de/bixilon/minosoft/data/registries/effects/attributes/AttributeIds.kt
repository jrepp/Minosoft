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

package de.bixilon.minosoft.data.registries.effects.attributes

import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/**
 * The ids of the attributes, the network uses them instead of the names since 1.20.5.
 */
object AttributeIds {
    private val V_1_21_1 = arrayOf(
        "generic.armor", "generic.armor_toughness", "generic.attack_damage", "generic.attack_knockback",
        "generic.attack_speed", "player.block_break_speed", "player.block_interaction_range", "generic.burning_time",
        "generic.explosion_knockback_resistance", "player.entity_interaction_range", "generic.fall_damage_multiplier", "generic.flying_speed",
        "generic.follow_range", "generic.gravity", "generic.jump_strength", "generic.knockback_resistance",
        "generic.luck", "generic.max_absorption", "generic.max_health", "player.mining_efficiency",
        "generic.movement_efficiency", "generic.movement_speed", "generic.oxygen_bonus", "generic.safe_fall_distance",
        "generic.scale", "player.sneaking_speed", "zombie.spawn_reinforcements", "generic.step_height",
        "player.submerged_mining_speed", "player.sweeping_damage_ratio", "generic.water_movement_efficiency",
    ).map { minecraft(it) }

    operator fun get(id: Int): ResourceLocation = V_1_21_1.getOrNull(id) ?: throw IllegalArgumentException("Unknown attribute: $id")
}
