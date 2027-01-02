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
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.modding.api.recipe.RecipePage
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.modding.api.recipe.RecipeResource
import de.bixilon.minosoft.modding.api.recipe.RecipeResourceColors
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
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
    fun brokenProviderIsCalledOnceAndDoesNotHideOtherProviders() {
        val recipe = ShapelessRecipe("", null, arrayOf(Ingredient(arrayOf(ore))), dust)
        var calls = 0
        val bad = RecipePages.register(minecraft("broken")) { key, _ ->
            if (key != id) return@register emptyList()
            calls++
            throw NoClassDefFoundError("test missing capability")
        }
        bad.use {
            RecipePages.register(minecraft("good")) { key, _ ->
                if (key == id) listOf(RecipePage(minecraft("press"), emptyList(), listOf(extra))) else emptyList()
            }.use {
                repeat(2) {
                    val row = RecipeDisplay.pages(id, recipe, RecipePages.snapshot()).single()
                    assertEquals(extra, row.outputs.single())
                }
                assertEquals(1, calls)
            }
        }
        RecipePages.register(minecraft("broken")) { _, _ -> emptyList() }.close()
    }

    @Test
    fun overBudgetProviderLeavesVanillaRecipeAvailable() {
        val recipe = ShapelessRecipe("", null, arrayOf(Ingredient(arrayOf(ore))), dust)
        RecipePages.register(minecraft("bad_count")) { _, _ ->
            List(3) { RecipePage(minecraft("press"), emptyList(), listOf(extra)) }
        }.use {
            val row = RecipeDisplay.pages(id, recipe, RecipePages.snapshot()).single()
            assertEquals(dust, row.outputs.single())
        }
    }

    @Test
    fun resourceNavigationSeparatesRegistriesTagsAndDirections() {
        val steam = minecraft("steam")
        val liquid = RecipeResource(minecraft("fluid"), steam)
        val gas = RecipeResource(minecraft("gas"), steam)
        val tag = liquid.copy(tag = true)
        val input = ProcessInput.AnyOf(listOf(
            ProcessInput.Resource(liquid.registry, steam, 25),
            ProcessInput.Resource(tag.registry, steam, 50, tag = true),
        ))
        val product = ProcessOutput(ProcessProduct.Resource(gas.registry, steam, 75), 0.25)
        val recipe = ProcessingRecipe(minecraft("boiler"), listOf(ProcessConversion(listOf(input), listOf(product))))
        val row = RecipeDisplay.pages(id, recipe, RecipePages.snapshot()).single()
        val inputSlot = row.resourcesIn.single()
        assertEquals(2, inputSlot.choices.size)
        assertEquals(50L, inputSlot.displayed(tag).amount)
        assertTrue(row.matches(RecipeTarget.Material(liquid), RecipeLookup.USES))
        assertTrue(row.matches(RecipeTarget.Material(tag), RecipeLookup.USES))
        assertFalse(row.matches(RecipeTarget.Material(gas), RecipeLookup.USES))
        assertTrue(row.matches(RecipeTarget.Material(gas), RecipeLookup.RECIPES))
        assertFalse(row.matches(RecipeTarget.Material(liquid), RecipeLookup.RECIPES))
        assertFalse(row.matches(steam, RecipeLookup.RECIPES))
        val symbol = RecipeSymbol(inputSlot.displayed(liquid), inputSlot)
        assertTrue("50 fluid #minecraft:steam" in symbol.next().tooltip())
        assertEquals(liquid, symbol.next().next().quantity.resource)
        assertTrue("2 alternatives" in row.resourceSummary())
        assertTrue("25%" in row.resourceSummary())
        assertTrue("75 gas minecraft:steam" in row.searchText)
        val out = row.resourcesOut.single()
        val gasSymbol = RecipeSymbol(out.choices.single(), out)
        assertTrue("25% chance" in gasSymbol.tooltip())
        fun pixels(icon: RecipeSymbol): Set<Pair<Int, Int>> = buildSet {
            icon.paint { x, y, width, height, _ ->
                assertTrue(x >= 0 && y >= 0 && x + width <= 18 && y + height <= 18)
                for (dx in 0 until width) for (dy in 0 until height) add(x + dx to y + dy)
            }
        }
        assertTrue(pixels(symbol).isNotEmpty())
        assertTrue(pixels(gasSymbol).isNotEmpty())
        assertTrue(pixels(symbol) != pixels(gasSymbol))
    }

    @Test
    fun scopedColorsRetireAndDoNotTintTags() {
        val key = RecipeResource(minecraft("fluid"), minecraft("test_oil"))
        val color = RGBAColor(60, 70, 80, 255)
        RecipeResourceColors.register(minecraft("test_color")) { color }.use {
            assertEquals(color, RecipeResourceColors.resolve(key))
            assertEquals(null, RecipeResourceColors.resolve(key.copy(tag = true)))
        }
        assertEquals(null, RecipeResourceColors.resolve(key))
    }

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
        assertTrue(first.matches(extra.item.identifier, RecipeLookup.RECIPES))
        assertFalse(second.matches(extra.item.identifier, RecipeLookup.RECIPES))
        assertTrue(second.matches(dust.item.identifier, RecipeLookup.USES))
        assertFalse(first.matches(dust.item.identifier, RecipeLookup.USES))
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
        assertTrue(page.matches(extra.item.identifier, RecipeLookup.USES))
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
            assertTrue(row.matches(ore.item.identifier, RecipeLookup.RECIPES))
            assertTrue(RecipeDisplay.pages(minecraft("other"), recipe, providers).single().matches(dust.item.identifier, RecipeLookup.RECIPES))
        } finally {
            handle.close()
        }
        assertTrue(RecipeDisplay.pages(id, recipe, providers).single().matches(dust.item.identifier, RecipeLookup.RECIPES))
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
