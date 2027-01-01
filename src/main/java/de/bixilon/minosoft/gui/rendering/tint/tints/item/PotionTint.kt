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

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.effects.potion.Potion
import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.data.text.formatting.color.Colored
import de.bixilon.minosoft.data.text.formatting.color.Colors
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBColor.Companion.rgb
import de.bixilon.minosoft.gui.rendering.tint.TintProvider
import de.bixilon.minosoft.gui.rendering.tint.TintProviderFlags

/** Colors the liquid of a potion (or the head of a tipped arrow) like the effects it has. */
class PotionTint(private val registries: Registries) : TintProvider {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>()

    override fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor {
        if (tintIndex != 0) return Colors.WHITE_RGB
        val nbt = stack.nbt.nbt
        nbt[CUSTOM_COLOR]?.toInt()?.let { return (it and 0xFFFFFF).rgb() }

        val potion = registries.potion[nbt[POTION]]
        val effects = (potion?.effects ?: emptyList()) + custom(nbt[CUSTOM_EFFECTS])
        if (effects.isEmpty() && potion == null && registries.potion[EMPTY] != null) return NOTHING
        return mix(effects)
    }

    private fun custom(data: Any?): List<Potion.Effect> {
        return data.nullCast<List<Map<String, Any>>>()?.mapNotNull {
            val type = registries.statusEffect[it["id"]] ?: return@mapNotNull null
            Potion.Effect(type, it["amplifier"]?.toInt() ?: 0, it["show_particles"]?.toBoolean() ?: true)
        } ?: emptyList()
    }

    companion object {
        const val POTION = "Potion"
        const val CUSTOM_COLOR = "CustomPotionColor"
        const val CUSTOM_EFFECTS = "custom_potion_effects"
        private const val EMPTY = "minecraft:empty"

        val WATER = 0x385DC6.rgb()

        /** A bottle that does not even say it is water, before 1.20.5. */
        val NOTHING = 0xF800F8.rgb()

        /** Stronger effects count more. */
        fun mix(effects: List<Potion.Effect>): RGBColor {
            var red = 0
            var green = 0
            var blue = 0
            var total = 0
            for (effect in effects) {
                if (!effect.visible) continue
                val color = effect.type.nullCast<Colored>()?.color ?: continue
                val weight = effect.amplifier + 1
                red += color.red * weight
                green += color.green * weight
                blue += color.blue * weight
                total += weight
            }
            if (total <= 0) return WATER
            return RGBColor(red / total, green / total, blue / total)
        }
    }
}
