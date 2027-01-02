/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.registries.identified.displayIdentifier
import de.bixilon.minosoft.data.registries.identified.displayLabel
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.modding.api.recipe.RecipeResource
import de.bixilon.minosoft.modding.api.recipe.RecipeResourceColors
import de.bixilon.minosoft.modding.api.recipe.ResourceQuantity
import de.bixilon.minosoft.modding.api.recipe.ResourceSlot
import java.math.BigDecimal

internal sealed interface RecipeTarget {
    val label: String

    data class Stack(val item: Item) : RecipeTarget {
        override val label get() = item.displayLabel ?: item.displayIdentifier.path.replace('_', ' ')
    }

    data class Material(val key: RecipeResource) : RecipeTarget {
        override val label get() = key.registry.path + " / " + key.name.replace('_', ' ')
    }
}

/** Symbols identify material kind. Recipe amounts have no tank capacity or fill fraction. */
internal class RecipeSymbol(val quantity: ResourceQuantity, private val slot: ResourceSlot) {
    val choiceIndex get() = slot.choices.indexOfFirst { it === quantity }.coerceAtLeast(0)

    fun next(): RecipeSymbol {
        if (slot.choices.size == 1) return this
        val index = choiceIndex
        return RecipeSymbol(slot.choices[(index + 1) % slot.choices.size], slot)
    }

    private val key = quantity.resource
    private val color = RecipeResourceColors.resolve(key) ?: when {
        key.tag -> GuiTheme.TEXT_MUTED
        key.registry.toString() == "minecraft:fluid" -> when (key.id.toString()) {
            "minecraft:water" -> RGBAColor(63, 118, 228, 255)
            "minecraft:lava" -> RGBAColor(255, 125, 35, 255)
            else -> GuiTheme.INFO
        }
        key.registry.path == "gas" -> GuiTheme.ACCENT
        else -> GuiTheme.TEXT_MUTED
    }

    fun tooltip() = buildString {
        append(quantity.label).append("\n").append(key.registry)
        quantity.unit?.let { append(" / ").append(it) }
        if (slot.retained) append("\nRetained")
        if (slot.chance < 1.0) append("\n").append(BigDecimal.valueOf(slot.chance).movePointRight(2).stripTrailingZeros().toPlainString()).append("% chance")
        if (slot.choices.size > 1) {
            append("\nMiddle click for next alternative")
            for (choice in slot.choices.asSequence().filter { it != quantity }.take(4)) append("\n").append(choice.label)
            if (slot.choices.size > 5) append("\n+").append(slot.choices.size - 5).append(" more")
        }
    }

    fun draw(painter: ThemePainter, origin: Vec2f) {
        paint { x, y, width, height, tint ->
            painter.fill(origin + Vec2f(x, y), Vec2f(width, height), tint)
        }
    }

    internal fun paint(rect: (Int, Int, Int, Int, RGBAColor) -> Unit) {
        fun bar(x: Int, y: Int, w: Int, h: Int, tint: RGBAColor = color) = rect(x, y, w, h, tint)
        val shine = color.mix(GuiTheme.TEXT, 0.7f)
        when (key.registry.path) {
            "fluid" -> {
                bar(8, 2, 2, 3)
                bar(7, 5, 4, 2)
                bar(6, 7, 6, 1)
                bar(5, 8, 8, 2)
                bar(4, 10, 10, 3)
                bar(5, 13, 8, 1)
                bar(6, 14, 6, 1)
                bar(6, 10, 1, 3, shine)
            }
            "gas" -> {
                bar(4, 10, 7, 4)
                bar(5, 9, 5, 6)
                bar(6, 10, 2, 1, shine)
                bar(10, 4, 5, 3)
                bar(11, 3, 3, 5)
                bar(4, 4, 2, 2, shine)
            }
            else -> {
                bar(7, 3, 4, 12)
                bar(5, 5, 8, 8)
                bar(3, 7, 12, 4)
                bar(6, 6, 3, 3, shine)
            }
        }
        if (slot.choices.size > 1 || key.tag) {
            bar(12, 13, 5, 1, GuiTheme.TEXT)
            bar(14, 11, 1, 5, GuiTheme.TEXT)
        }
    }
}
