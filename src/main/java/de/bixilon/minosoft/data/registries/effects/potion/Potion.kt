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

package de.bixilon.minosoft.data.registries.effects.potion

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import de.bixilon.minosoft.data.registries.effects.StatusEffectType
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.data.registries.registries.registry.RegistryItem
import de.bixilon.minosoft.data.registries.registries.registry.codec.IdentifierCodec

/** What a bottle or an arrow contains. */
class Potion(
    override val identifier: ResourceLocation,
    val effects: List<Effect>,
) : RegistryItem() {

    /** Longer and stronger variants have the same name. */
    val name: String get() = identifier.path.removePrefix("long_").removePrefix("strong_")

    override fun toString() = identifier.toString()

    data class Effect(val type: StatusEffectType, val amplifier: Int, val visible: Boolean = true)

    companion object : IdentifierCodec<Potion> {

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): Potion {
            val effects = data["effects"].nullCast<List<Map<String, Any>>>()?.mapNotNull {
                val type = registries?.statusEffect?.get(it["effect"]) ?: return@mapNotNull null
                Effect(type, it["amplifier"]?.toInt() ?: 0, it["visible"]?.toBoolean() ?: true)
            }
            return Potion(identifier, effects ?: emptyList())
        }
    }
}
