/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import mezz.jei.api.gui.drawable.IDrawable
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback
import mezz.jei.api.gui.ingredient.IRecipeSlotView
import mezz.jei.api.gui.ingredient.IRecipeSlotsView
import mezz.jei.api.ingredients.IIngredientRenderer
import mezz.jei.api.ingredients.IIngredientType
import mezz.jei.api.ingredients.ITypedIngredient
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.recipe.category.IRecipeCategory
import java.util.Optional

internal class JeiChoice<T>(private val kind: IIngredientType<T>, private val value: T) : ITypedIngredient<T> {
    override fun getType() = kind
    override fun getIngredient() = value
}

internal class JeiSlot(val role: RecipeIngredientRole, val x: Int, val y: Int) {
    var name: String? = null
    val choices = mutableListOf<ITypedIngredient<*>>()
    val callbacks = mutableListOf<IRecipeSlotTooltipCallback>()
    val renderers = mutableListOf<Renderer>()
    var background: Layer? = null
    var overlay: Layer? = null
    val tooltipGuard = RecipeCallback("jei/tooltip")
    val drawGuard = RecipeCallback("jei/renderer")

    class Layer(val image: IDrawable, val x: Int, val y: Int) {
        init { require(x in -4096..4096 && y in -4096..4096) }
        fun draw(graphics: JeiGraphics) = image.draw(graphics, x, y)
    }

    interface Renderer {
        val type: IIngredientType<*>
        val width: Int
        val height: Int
        fun draw(graphics: JeiGraphics, value: Any)
        fun lines(value: Any, flag: JeiMinecraft.Flag): List<JeiMinecraft.Component>
    }

    fun <T> renderer(kind: IIngredientType<T>, callback: IIngredientRenderer<T>) {
        require(renderers.size < 16)
        val w = callback.width
        val h = callback.height
        require(w in 1..4096 && h in 1..4096)
        renderers.add(object : Renderer {
            override val type = kind
            override val width = w
            override val height = h
            override fun draw(graphics: JeiGraphics, value: Any) = callback.render(graphics, kind.ingredientClass.cast(value))
            override fun lines(value: Any, flag: JeiMinecraft.Flag) = callback.getTooltip(kind.ingredientClass.cast(value), flag)
        })
    }

    fun view(index: Int) = object : IRecipeSlotView {
        override fun getAllIngredients() = choices.stream()
        override fun getDisplayedIngredient() = Optional.ofNullable(choices.getOrNull(index))
        override fun getSlotName() = Optional.ofNullable(name)
        override fun getRole() = this@JeiSlot.role
    }
}

internal class JeiCategory(
    val background: () -> IDrawable?,
    val draw: (IRecipeSlotsView, JeiGraphics, Double, Double) -> Unit,
)

class JeiPresentation internal constructor(slots: List<JeiSlot?>, category: JeiCategory) {
    private class State(val slots: List<JeiSlot?>, val category: JeiCategory)
    @Volatile private var live: QuiescentCallback<State>? = QuiescentCallback(State(slots, category))
    private val categoryGuard = RecipeCallback("jei/category")
    val active get() = live != null

    internal fun retire() {
        val old = live
        live = null
        old?.close()
    }

    data class Frame(val width: Int, val height: Int, val commands: List<JeiGraphics.Draw>)
    data class Layers(val background: Frame?, val content: Frame?, val overlay: Frame?)

    data class Box(val x: Int, val y: Int, val width: Int, val height: Int)
    data class Canvas(val width: Int, val height: Int, val slots: List<Box?>)

    fun canvas(available: Int): Canvas? = live?.invoke { state ->
        categoryGuard.run(null) {
            val image = state.category.background() ?: return@run null
            val w = image.width
            val h = image.height
            if (w !in 1..minOf(available, 4096) || h !in 1..512) return@run null
            val boxes = mutableListOf<Box?>()
            for (slot in state.slots) {
                if (slot == null || slot.choices.isEmpty()) {
                    boxes.add(null)
                    continue
                }
                val width = maxOf(16, slot.renderers.maxOfOrNull { it.width } ?: 16)
                val height = maxOf(16, slot.renderers.maxOfOrNull { it.height } ?: 16)
                if (slot.x < 0 || slot.y < 0 || slot.x + width > w || slot.y + height > h) return@run null
                if (boxes.any { b -> b != null && slot.x < b.x + b.width && slot.x + width > b.x &&
                            slot.y < b.y + b.height && slot.y + height > b.y }) return@run null
                boxes.add(Box(slot.x, slot.y, width, height))
            }
            Canvas(w, h, boxes)
        }
    }

    fun category(indices: List<Int>, width: Int, height: Int, mouseX: Double = -1.0, mouseY: Double = -1.0): Frame? = live?.invoke { state ->
        categoryGuard.run(null) {
            val views = state.slots.mapIndexedNotNull { i, slot -> slot?.view(indices.getOrElse(i) { 0 }) }
            frame(width, height) { graphics ->
                state.category.background()?.draw(graphics)
                state.category.draw(IRecipeSlotsView { java.util.List.copyOf(views) }, graphics, mouseX, mouseY)
            }
        }
    }

    fun draw(index: Int, choice: Int): Layers? = live?.invoke { state ->
        val slot = state.slots.getOrNull(index) ?: return@invoke null
        val entry = slot.choices.getOrNull(choice) ?: return@invoke null
        val renderer = slot.renderers.lastOrNull { it.type === entry.type }
        slot.drawGuard.run(null) {
            Layers(
                slot.background?.let { frame(16, 16, it::draw) },
                renderer?.let { frame(it.width, it.height) { graphics -> it.draw(graphics, entry.ingredient) } },
                slot.overlay?.let { frame(16, 16, it::draw) },
            )
        }
    }

    fun tooltip(index: Int, choice: Int, advanced: Boolean, base: String): List<String>? = live?.invoke { state ->
        val slot = state.slots.getOrNull(index) ?: return@invoke null
        val entry = slot.choices.getOrNull(choice) ?: return@invoke null
        val renderer = slot.renderers.lastOrNull { it.type === entry.type }
        if (renderer == null && slot.callbacks.isEmpty()) return@invoke null
        slot.tooltipGuard.run(null) {
            val flag = if (advanced) JeiMinecraft.Flag.ADVANCED else JeiMinecraft.Flag.NORMAL
            val initial = renderer?.lines(entry.ingredient, flag).orEmpty()
            require(initial.size in 0..64)
            val lines = ArrayList<JeiMinecraft.Component>()
            if (initial.isEmpty()) lines.add(JeiMinecraft.Component.literal(base)) else lines.addAll(initial)
            val view = slot.view(choice)
            for (callback in slot.callbacks) {
                callback.onTooltip(view, lines)
                require(lines.size <= 64)
            }
            var remaining = 8192
            lines.map {
                val text = JeiMinecraft.bounded(it.string)
                remaining -= text.length
                require(remaining >= 0)
                text
            }
        }
    }

    companion object {
        private fun frame(width: Int, height: Int, draw: (JeiGraphics) -> Unit): Frame? {
            val graphics = JeiGraphics(width, height)
            draw(graphics)
            val commands = graphics.finish()
            return if (commands.isEmpty()) null else Frame(width, height, commands)
        }

        internal fun <T> category(entry: IRecipeCategory<T>, record: T) = JeiCategory({ entry.background }) { views, graphics, x, y ->
            entry.draw(record, views, graphics, x, y)
        }
    }
}
