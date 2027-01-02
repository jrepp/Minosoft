/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.modding.api.recipe.JeiLayouts
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.recipes.Recipe
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.builder.IRecipeSlotBuilder
import mezz.jei.api.ingredients.IIngredientType
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.recipe.RecipeType
import mezz.jei.api.recipe.category.IRecipeCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JeiRecipeLayoutTest {
    private val id = minecraft("plate")
    private val kind = minecraft("press")
    private val type = RecipeType.create("minecraft", "press", String::class.java)
    private val recipe = object : Recipe { override val category = null }
    private val adapter = object : JeiLayouts.Adapter {
        override fun resolve(category: ResourceLocation, record: Any) = JeiLayouts.Target(id, recipe)
        override fun stack(type: IIngredientType<*>?, value: Any) = ItemStack(object : Item(minecraft(value as String)) {}, 1)
    }

    private fun layouts(build: (IRecipeLayoutBuilder) -> Unit) = JeiLayouts().apply {
        addRecipeCategories(object : IRecipeCategory<String> {
            override fun getRecipeType() = type
            override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: String, focuses: IFocusGroup) = build(builder)
        })
        freeze()
    }

    @Test
    fun nativeLookupUsesAllChoicesAndKeepsGaps() {
        lateinit var retained: IRecipeSlotBuilder
        val layouts = layouts { builder ->
            retained = builder.addSlot(RecipeIngredientRole.INPUT, 18, 0)
            retained.addIngredientsUnsafe(listOf("iron", "copper"))
            builder.addSlot(RecipeIngredientRole.INPUT, 0, 18).addIngredientsUnsafe(listOf("die"))
            builder.addSlot(RecipeIngredientRole.OUTPUT, 80, 0).addIngredientsUnsafe(listOf("plate"))
        }
        val binding = requireNotNull(layouts.bind(type, kind, "press", adapter))
        layouts.close()
        assertFailsWith<IllegalStateException> { retained.addIngredientsUnsafe(listOf("late")) }
        val provider = RecipePages.Provider { _, _ -> listOf(binding.page) }
        val row = RecipeDisplay.pages(id, recipe, provider).single()
        assertEquals(2, row.columns)
        assertEquals(listOf(null, "copper", "die", null), row.cells(minecraft("copper")).map { it?.item?.identifier?.path })
        assertTrue(row.matches(minecraft("iron"), RecipeLookup.USES))
        assertTrue(row.matches(minecraft("copper"), RecipeLookup.USES))
        assertTrue(row.matches(id, RecipeLookup.RECIPES))
    }

    @Test
    fun boundsRejectExcessiveSlotsAndAvoidMisleadingOutputs() {
        val excessive = layouts { builder ->
            repeat(49) { builder.addSlot(RecipeIngredientRole.INPUT, it, 0) }
        }
        assertFailsWith<IllegalArgumentException> { excessive.bind(type, kind, "press", adapter) }
        val ambiguous = layouts { builder ->
            builder.addSlot(RecipeIngredientRole.OUTPUT, 0, 0).addIngredientsUnsafe(listOf("a", "b"))
        }
        assertNull(ambiguous.bind(type, kind, "press", adapter))
        assertNull(ambiguous.bind(RecipeType.create("minecraft", "press", Int::class.java), kind, 1, adapter))
    }
}
