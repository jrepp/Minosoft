/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.modding.api.recipe.RecipePage
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.recipes.processing.ProcessConversion
import de.bixilon.minosoft.recipes.processing.ProcessEnergy
import de.bixilon.minosoft.recipes.processing.ProcessInput
import de.bixilon.minosoft.recipes.processing.ProcessOutput
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import de.bixilon.minosoft.recipes.processing.ProcessingRecipe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecipePagesTest {
    private fun stack(name: String) = ItemStack(object : Item(minecraft(name)) {}, 1)
    private val ore = stack("iron_ore")
    private val dust = stack("iron_dust")
    private val extra = stack("gold_dust")
    private val id = minecraft("test_process")

    @Test
    fun directionsKeepSeparateInputsByproductsAndUnits() {
        val water = ProcessInput.Resource(minecraft("fluid"), minecraft("water"), 250)
        val forward = ProcessConversion(
            listOf(ProcessInput.Items(listOf(ore), 2), water),
            listOf(ProcessOutput(ProcessProduct.Item(dust)), ProcessOutput(ProcessProduct.Item(extra), 0.125)),
        )
        val reverse = ProcessConversion(listOf(ProcessInput.Items(listOf(dust), 1)), listOf(ProcessOutput(ProcessProduct.Item(ore))))
        val recipe = ProcessingRecipe(minecraft("crusher"), listOf(forward, reverse), 80, ProcessEnergy(minecraft("joule"), 120.toBigDecimal()))
        val rows = RecipeDisplay.pages(id, recipe, RecipePages.snapshot())
        assertEquals(2, rows.size)
        val (first, second) = rows
        assertEquals(2, first.cells(null).single()?.count)
        assertEquals(1, ore.count)
        assertTrue(first.matches(extra.item.identifier, JeiLookup.RECIPES))
        assertFalse(second.matches(extra.item.identifier, JeiLookup.RECIPES))
        assertTrue(second.matches(dust.item.identifier, JeiLookup.USES))
        assertFalse(first.matches(dust.item.identifier, JeiLookup.USES))
        for (text in listOf("250 fluid minecraft:water", "12.5%", "120 joule", "80 ticks", "crusher")) {
            assertTrue(text in first.searchText, text)
        }
        assertTrue(rows.all { it.recipe === recipe && it.identifier == id })
    }

    @Test
    fun nestedAlternativesShareOneSlotWithIndependentCounts() {
        val choices = ProcessInput.AnyOf(listOf(
            ProcessInput.Items(listOf(ore), 3),
            ProcessInput.AnyOf(listOf(ProcessInput.Items(listOf(extra), 2))),
        ))
        val conversion = ProcessConversion(listOf(choices), listOf(ProcessOutput(ProcessProduct.Item(dust))))
        val recipe = ProcessingRecipe(minecraft("crusher"), listOf(conversion))
        val page = RecipeDisplay.pages(id, recipe, RecipePages.snapshot()).single()
        assertTrue(page.matches(extra.item.identifier, JeiLookup.USES))
        assertEquals(2, page.cells(extra.item.identifier).single()?.count)
        assertEquals(3, page.cells(ore.item.identifier).single()?.count)
    }

    @Test
    fun closedProviderCannotRunThroughExistingSnapshot() {
        val recipe = ShapelessRecipe("", null, arrayOf(Ingredient(arrayOf(ore))), dust)
        val choices = arrayOf<ItemStack?>(extra)
        val page = RecipePage(minecraft("press"), listOf(Ingredient(choices)), listOf(ore))
        choices[0] = null
        val handle = RecipePages.register(minecraft("test_provider")) { key, _ -> if (key == id) listOf(page) else emptyList() }
        val providers = RecipePages.snapshot()
        try {
            val row = RecipeDisplay.pages(id, recipe, providers).single()
            assertEquals(extra, row.cells(null).single())
            assertTrue(row.matches(ore.item.identifier, JeiLookup.RECIPES))
            assertTrue(RecipeDisplay.pages(minecraft("other"), recipe, providers).single().matches(dust.item.identifier, JeiLookup.RECIPES))
        } finally {
            handle.close()
        }
        assertTrue(RecipeDisplay.pages(id, recipe, providers).single().matches(dust.item.identifier, JeiLookup.RECIPES))
    }

    @Test
    fun pageLimitsAndMultiOutputGeometry() {
        assertFailsWith<IllegalArgumentException> { RecipePage(id, emptyList(), List(17) { ore }) }
        assertFailsWith<IllegalArgumentException> { RecipePage(id, emptyList(), emptyList(), 0) }
        for (width in listOf(108f, 160f, 320f)) {
            val positions = recipeIconPositions(width, 12f, 9, 16, 3)
            assertEquals(25, positions.size)
            assertTrue(positions.all { it.x >= 0 && it.x + 18f <= width })
            assertTrue(positions.take(9).maxOf { it.x } + 18f < positions.drop(9).minOf { it.x })
        }
    }
}
