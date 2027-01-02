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
import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.helpers.IPlatformFluidHelper
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft
import mezz.jei.api.gui.drawable.IDrawable
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.builder.IRecipeSlotBuilder
import mezz.jei.api.ingredients.IIngredientRenderer
import mezz.jei.api.ingredients.IIngredientType
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.recipe.RecipeType
import mezz.jei.api.recipe.category.IRecipeCategory
import mezz.jei.api.registration.IRecipeCategoryRegistration

/** Session-local translator. Presentation callbacks retire with their owning provider. */
class JeiLayouts internal constructor(private val ingredients: JeiIngredients? = null) : IRecipeCategoryRegistration {
    class Target(val id: ResourceLocation, val recipe: Recipe)

    interface Adapter {
        fun resolve(category: ResourceLocation, record: Any): Target?
        fun stack(type: IIngredientType<*>?, value: Any): ItemStack?
    }

    interface ResourceAdapter : Adapter {
        /** Resolve non-item values before falling back to stack. */
        fun resource(type: IIngredientType<*>?, value: Any): ResourceQuantity?
    }

    /** The owning session supplies item lookup and the unit used by its platform. */
    abstract class PlatformAdapter(private val unit: ResourceLocation, private val lookup: (ResourceLocation) -> ItemStack?) : ResourceAdapter {
        override fun resource(type: IIngredientType<*>?, value: Any): ResourceQuantity? {
            if (value !is JeiMinecraft.FluidStack || value.isEmpty) return null
            val id = value.fluid.id
            val fluid = RecipeResource(ResourceLocation("minecraft", "fluid"), ResourceLocation(id.namespace, id.path))
            return ResourceQuantity(fluid, value.amount.toLong(), unit)
        }

        override fun stack(type: IIngredientType<*>?, value: Any): ItemStack? {
            if (value !is JeiMinecraft.Stack || value.count !in 1..9999) return null
            val item = lookup(ResourceLocation(value.id.namespace, value.id.path)) ?: return null
            return ItemStack(item.item, value.count)
        }
    }

    private val thread = Thread.currentThread().threadId()
    private fun interface Category {
        fun render(value: Any, layout: IRecipeLayoutBuilder): JeiCategory?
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
            if (!entry.isHandled(record)) return@Category null
            entry.setRecipe(layout, record, EmptyFocus)
            JeiPresentation.category(entry, record)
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
            val draw = category.render(value, layout) ?: return null
            val page = layout.page(id, draw) ?: return null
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
            slots.forEach {
                it.values.clear()
                it.resources.clear()
            }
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
            val presentation = JeiSlot(role, x, y)
            val values = mutableListOf<ItemStack>()
            val resources = mutableListOf<ResourceQuantity>()

            override fun <T> setCustomRenderer(type: IIngredientType<T>, renderer: IIngredientRenderer<T>): IRecipeSlotBuilder {
                active()
                presentation.renderer(type, renderer)
                return this
            }

            override fun addTooltipCallback(callback: IRecipeSlotTooltipCallback): IRecipeSlotBuilder {
                active()
                require(presentation.callbacks.size < 16)
                presentation.callbacks.add(callback)
                return this
            }

            override fun setBackground(drawable: IDrawable, x: Int, y: Int): IRecipeSlotBuilder {
                active()
                presentation.background = JeiSlot.Layer(drawable, x, y)
                return this
            }

            override fun setOverlay(drawable: IDrawable, x: Int, y: Int): IRecipeSlotBuilder {
                active()
                presentation.overlay = JeiSlot.Layer(drawable, x, y)
                return this
            }

            override fun setFluidRenderer(capacity: Long, showCapacity: Boolean, width: Int, height: Int): IRecipeSlotBuilder {
                active()
                // Native symbols use the ingredient amount, never the tank capacity.
                require(capacity > 0 && width in 1..4096 && height in 1..4096)
                return this
            }

            override fun setSlotName(name: String): IRecipeSlotBuilder {
                active()
                require(name.length <= 256)
                presentation.name = name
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
                require(--choices >= 0 && values.size + resources.size < 4096)
                require(value != null && (type == null || type.ingredientClass.isInstance(value)))
                if (role == RecipeIngredientRole.RENDER_ONLY) return
                val kind = type ?: when (value) {
                    is JeiMinecraft.Stack -> VanillaTypes.ITEM_STACK
                    is JeiMinecraft.FluidStack -> IPlatformFluidHelper.FLUID
                    else -> IIngredientType { value.javaClass }
                }
                ingredients?.apply(presentation, kind)
                presentation.choices.add(choice(kind, value))
                val resolver = checkNotNull(adapter)
                val quantity = (resolver as? ResourceAdapter)?.resource(type, value)
                if (quantity != null) {
                    resources.add(quantity)
                    return
                }
                val stack = resolver.stack(type, value)
                if (stack == null) unmapped = true else values.add(stack)
            }
        }

        private fun <T> choice(kind: IIngredientType<T>, value: Any) = JeiChoice(kind, kind.ingredientClass.cast(value))

        fun page(category: ResourceLocation, draw: JeiCategory): RecipePage? {
            if (unmapped) return null
            val ordered = slots.sortedWith(compareBy({ it.y }, { it.x }))
            if (ordered.any { it.values.isNotEmpty() && it.resources.isNotEmpty() }) return null
            val materials = ordered.filter { it.resources.isNotEmpty() }
            val sources = materials.filter { it.role != RecipeIngredientRole.OUTPUT }
            val products = materials.filter { it.role == RecipeIngredientRole.OUTPUT }
            val resourceInputs = sources
                .map { ResourceSlot(it.resources, retained = it.role == RecipeIngredientRole.CATALYST) }
            val resourceOutputs = products
                .map { ResourceSlot(it.resources) }
            val items = ordered.filter { it.resources.isEmpty() && it.role != RecipeIngredientRole.RENDER_ONLY }
            val inputs = items.filter { it.role == RecipeIngredientRole.INPUT || it.role == RecipeIngredientRole.CATALYST }
            val outputs = items.filter { it.role == RecipeIngredientRole.OUTPUT }
            if (outputs.size + resourceOutputs.size !in 1..16 || resourceInputs.size > 32) return null
            if (outputs.any { it.values.size != 1 } || resourceOutputs.any { it.choices.size != 1 }) return null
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
            return RecipePage(category, ingredients, outputs.map { it.values.single() }, columns,
                notes.joinToString(", "), resourceInputs, resourceOutputs).also { page ->
                val display = cells + sources + outputs + products
                page.presentation = JeiPresentation(display.map { it?.presentation }, draw)
            }
        }
    }
}
