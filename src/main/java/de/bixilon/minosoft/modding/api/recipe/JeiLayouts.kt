/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.Recipe
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.builder.IRecipeSlotBuilder
import mezz.jei.api.ingredients.IIngredientType
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.recipe.RecipeType
import mezz.jei.api.recipe.category.IRecipeCategory
import mezz.jei.api.registration.IRecipeCategoryRegistration

/** Session-local translator. Only native pages survive publication. */
class JeiLayouts internal constructor() : IRecipeCategoryRegistration {
    class Target(val id: ResourceLocation, val recipe: Recipe)

    interface Adapter {
        fun resolve(category: ResourceLocation, record: Any): Target?
        fun stack(type: IIngredientType<*>?, value: Any): ItemStack?
    }

    private val thread = Thread.currentThread().threadId()
    private fun interface Category {
        fun render(value: Any, layout: IRecipeLayoutBuilder): Boolean
    }

    private val categories = HashMap<RecipeType<*>, Category>()
    private var collecting = true
    private var remaining = 256
    private var choices = 262144

    override fun addRecipeCategories(vararg entries: IRecipeCategory<*>) {
        check(Thread.currentThread().threadId() == thread && collecting)
        collecting = false
        require(entries.size in 1..remaining)
        remaining -= entries.size
        for (entry in entries) {
            collect(entry)
        }
        collecting = true
    }

    private fun <T> collect(entry: IRecipeCategory<T>) {
        val type = entry.recipeType
        val renderer = Category { value, layout ->
            val record = type.recipeClass.cast(value)
            if (!entry.isHandled(record)) return@Category false
            entry.setRecipe(layout, record, EmptyFocus)
            true
        }
        require(categories.putIfAbsent(type, renderer) == null) { "Duplicate JEI category" }
    }

    internal fun freeze() {
        check(collecting)
        collecting = false
    }

    internal fun close() {
        collecting = false
        categories.clear()
    }

    internal fun bind(type: RecipeType<*>, id: ResourceLocation, value: Any, adapter: Adapter): JeiPlugins.Binding? {
        val category = categories[type] ?: return null
        val target = adapter.resolve(id, value) ?: return null
        val layout = Layout(adapter)
        try {
            if (!category.render(value, layout)) return null
            val page = layout.page(id) ?: return null
            return JeiPlugins.Binding(target.id, target.recipe, page)
        } finally {
            layout.close()
        }
    }

    private object EmptyFocus : IFocusGroup {
        override fun isEmpty() = true
        override fun getAllFocuses() = emptyList<Any>()
    }

    private inner class Layout(private var adapter: Adapter?) : IRecipeLayoutBuilder {
        private val slots = mutableListOf<Slot>()
        private var shapeless = false
        private var unmapped = false

        fun close() {
            adapter = null
            slots.forEach { it.values.clear() }
            slots.clear()
        }

        private fun active() {
            check(Thread.currentThread().threadId() == thread && adapter != null)
        }

        override fun setShapeless() {
            active()
            shapeless = true
        }

        override fun addSlot(role: RecipeIngredientRole, x: Int, y: Int): IRecipeSlotBuilder {
            active()
            require(slots.size < 48 && x in -4096..4096 && y in -4096..4096)
            return Slot(role, x, y).also { slots.add(it) }
        }

        private inner class Slot(val role: RecipeIngredientRole, val x: Int, val y: Int) : IRecipeSlotBuilder {
            val values = mutableListOf<ItemStack>()

            override fun setSlotName(name: String): IRecipeSlotBuilder {
                active()
                require(name.length <= 256)
                return this
            }

            override fun <T> addIngredient(type: IIngredientType<T>, ingredient: T): IRecipeSlotBuilder {
                append(type, ingredient)
                return this
            }

            override fun <T> addIngredients(type: IIngredientType<T>, ingredients: List<T>): IRecipeSlotBuilder {
                active()
                require(ingredients.size in 0..choices)
                for (item in ingredients) append(type, item)
                return this
            }

            override fun addIngredientsUnsafe(ingredients: List<*>): IRecipeSlotBuilder {
                active()
                require(ingredients.size in 0..choices)
                for (item in ingredients) append(null, item)
                return this
            }

            private fun append(type: IIngredientType<*>?, value: Any?) {
                active()
                require(--choices >= 0 && values.size < 4096)
                require(value != null && (type == null || type.ingredientClass.isInstance(value)))
                if (role == RecipeIngredientRole.RENDER_ONLY) return
                val stack = checkNotNull(adapter).stack(type, value)
                if (stack == null) unmapped = true else values.add(stack)
            }
        }

        fun page(category: ResourceLocation): RecipePage? {
            if (unmapped) return null
            val ordered = slots.sortedWith(compareBy({ it.y }, { it.x }))
            val inputs = ordered.filter { it.role == RecipeIngredientRole.INPUT || it.role == RecipeIngredientRole.CATALYST }
            val outputs = ordered.filter { it.role == RecipeIngredientRole.OUTPUT }
            if (outputs.isEmpty() || outputs.any { it.values.size != 1 } || outputs.size > 16) return null
            val notes = mutableListOf<String>()
            val cells: List<Slot?>
            val columns: Int
            if (shapeless) {
                notes.add("Shapeless")
                cells = inputs
                columns = inputs.size.coerceIn(1, 3)
            } else {
                val xs = inputs.map { it.x }.distinct().sorted()
                val ys = inputs.map { it.y }.distinct()
                val grid = inputs.associateBy { it.x to it.y }
                if (xs.size > 3 || xs.size * ys.size > 32 || grid.size != inputs.size) return null
                columns = xs.size.coerceAtLeast(1)
                cells = ys.flatMap { y -> xs.map { x -> grid[x to y] } }
            }
            if (cells.size > 32) return null
            val ingredients = cells.mapIndexed { index, slot ->
                if (slot?.role == RecipeIngredientRole.CATALYST) notes.add("Keep slot ${index + 1}")
                Ingredient(slot?.values.orEmpty().toTypedArray())
            }
            return RecipePage(category, ingredients, outputs.map { it.values.single() }, columns, notes.joinToString(", "))
        }
    }
}
