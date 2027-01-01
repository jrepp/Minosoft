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

package de.bixilon.minosoft.gui.rendering.gui.gui.popper.item

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.language.translate.Translator
import de.bixilon.minosoft.data.registries.effects.potion.Potion
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.data.text.BaseComponent
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.gui.rendering.tint.tints.item.PotionTint

/** What the tooltip says about the contents of a bottle or an arrow. */
object PotionText {
    private val LEVELS = arrayOf("", " II", " III", " IV", " V")

    private fun potion(stack: ItemStack, registries: Registries): Potion? {
        val name = stack.nbt.nbt[PotionTint.POTION] ?: return null
        return registries.potion[name]
    }

    fun name(stack: ItemStack, registries: Registries, language: Translator?): ChatComponent? {
        if (stack.display.displayName != null) return null
        val potion = potion(stack, registries) ?: return null
        val item = stack.item.identifier
        val key = ResourceLocation(item.namespace, "item.${item.namespace}.${item.path}.effect.${potion.name}")
        return language?.translate(key, parent = null)?.apply { setFallbackColor(stack.rarity.color) }
    }

    fun effects(stack: ItemStack, registries: Registries, language: Translator?): List<ChatComponent> {
        return potion(stack, registries)?.effects?.map { effect ->
            val type = effect.type.identifier
            val name = language?.translate(ResourceLocation(type.namespace, "effect.${type.namespace}.${type.path}"), parent = null) ?: TextComponent(type.path)
            BaseComponent(name, TextComponent(LEVELS.getOrElse(effect.amplifier) { " ${effect.amplifier + 1}" })).apply { setFallbackColor(ChatColors.BLUE) }
        } ?: emptyList()
    }
}
