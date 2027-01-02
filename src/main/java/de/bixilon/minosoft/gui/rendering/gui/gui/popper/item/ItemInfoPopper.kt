/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.displayIdentifier
import de.bixilon.minosoft.data.registries.item.items.DurableItem
import de.bixilon.minosoft.data.text.BaseComponent
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.gui.popper.MouseTrackedPopper
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.modding.api.ModPackInventory

class ItemInfoPopper @JvmOverloads constructor(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    val stack: ItemStack,
    private val shortcuts: List<String> = emptyList(),
) : MouseTrackedPopper(guiRenderer, position) {
    private val textElement = TextElement(guiRenderer, "", background = null, parent = this)

    init {
        textElement.prefMaxSize = Vec2f(MAX_WIDTH, -1.0f)
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        textElement.render(offset + padding, consumer, options)
    }

    override fun forceSilentApply() {
        val text = BaseComponent(
            PotionText.name(stack, context.session.registries, context.session.language) ?: stack.getDisplayName(context.session.language),
        )
        stack.durability?.durability?.let {
            if (stack.item !is DurableItem) return@let
            val max = stack.item.maxDurability
            if (it in 0 until max) {
                text += TextComponent(" (${it}/${max})", color = ChatColors.DARK_GRAY)
            }
        }
        for (effect in PotionText.effects(stack, context.session.registries, context.session.language)) {
            text += "\n"
            text += effect
        }
        for (line in stack.display.lore) {
            text += "\n"
            text += line
        }
        stack.enchanting.enchantments.takeIf { it.isNotEmpty() }?.let {
            val language = context.session.language
            for ((enchantment, level) in it) {
                text += "\n"
                text += ChatComponent.of(enchantment, translator = language).apply { this.setFallbackColor(ChatColors.BLUE) }
                text += TextComponent(" $level", color = ChatColors.BLUE)
            }
        }
        ModPackInventory.current()?.mods?.firstOrNull { it.id == stack.item.identifier.namespace }?.let {
            text += "\n"
            text += TextComponent(it.name, color = GuiTheme.INFO).italic()
        }
        if (context.session.profiles.gui.hud.wawla.identifier) {
            text += "\n"
            text += TextComponent(stack.item.displayIdentifier, color = ChatColors.DARK_GRAY)
        }
        for (hint in shortcuts) {
            text += "\n"
            text += TextComponent(hint, color = GuiTheme.INFO)
        }
        textElement._chatComponent = text
        textElement.forceSilentApply()
        recalculateSize()
        super.forceSilentApply()
    }

    override fun onChildChange(child: Element) {
        recalculateSize()
    }

    private fun recalculateSize() {
        size = textElement.size + padding * 2.0f
    }

    private companion object {
        const val MAX_WIDTH = 240.0f
    }
}
