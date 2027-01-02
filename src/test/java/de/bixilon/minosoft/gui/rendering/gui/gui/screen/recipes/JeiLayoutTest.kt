/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.modding.api.recipe.CraftingGridTransfer
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.RecipeRegistry
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JeiLayoutTest {
    @Test
    fun recipeBookTracksUnlocksRevocationsAndResets() {
        val registry = RecipeRegistry()
        val chest = minecraft("chest")
        assertNull(registry.isUnlocked(chest))
        registry.updateBook(emptyList(), initialize = true)
        assertEquals(false, registry.isUnlocked(chest))
        registry.updateBook(listOf(chest))
        assertEquals(true, registry.isUnlocked(chest))
        registry.updateBook(listOf(chest), remove = true)
        assertEquals(false, registry.isUnlocked(chest))
        registry.updateBook(listOf(chest), initialize = true)
        assertEquals(true, registry.isUnlocked(chest))
        registry.clear()
        assertNull(registry.isUnlocked(chest))
    }

    @Test
    fun wrappedTitlesAndOutputsStayClearOfInputs() {
        for (width in listOf(108f, 160f, 240f, 320f)) {
            for (height in listOf(10f, 24f, 36f)) {
                val cells = recipeIconPositions(width, height, 14, 1, 3)
                assertEquals(15, cells.size)
                assertTrue(cells.all { it.y >= height + 4f && it.x >= 0 && it.x + 18f <= width })
                cells.forEachIndexed { index, a ->
                    assertTrue(cells.drop(index + 1).all { b ->
                        kotlin.math.abs(a.x - b.x) >= 18f || kotlin.math.abs(a.y - b.y) >= 18f
                    })
                }
            }
        }
    }

    @Test
    fun chestKeepsItsEmptyCenterAndShowsTheWoodBeingTraced() {
        fun stack(name: String) = ItemStack(object : Item(minecraft(name)) {}, 1)
        val oak = stack("oak_planks")
        val birch = stack("birch_planks")
        val ring = Array(9) { if (it == 4) Ingredient(emptyArray()) else Ingredient(arrayOf(oak, birch)) }
        val chest = RecipeDisplay.of(minecraft("chest"), ShapedRecipe(3, 3, "", null, ring, stack("chest")))
        assertEquals(3, chest.columns)
        assertEquals(List(9) { if (it == 4) null else oak }, chest.cells(null))
        assertEquals(List(9) { if (it == 4) null else birch }, chest.cells(birch.item.identifier))
        val positions = recipeIconPositions(240f, 10f, ring.size, 1, chest.columns)
        assertEquals(positions[1].x, positions[4].x)
        assertEquals(positions[3].y, positions[4].y)
        assertEquals(positions[4].y, positions.last().y)
        assertTrue(positions.last().x > positions[5].x + 18f)
    }

    @Test
    fun sticksStayVerticalAndSlabsStayHorizontal() {
        fun positions(width: Int, height: Int): List<Vec2f> {
            val inputs = Array(width * height) { Ingredient(emptyArray()) }
            val recipe = ShapedRecipe(width, height, "", null, inputs, null)
            val row = RecipeDisplay.of(minecraft("example"), recipe)
            return recipeIconPositions(200f, 10f, inputs.size, 0, row.columns)
        }
        assertEquals(1, positions(1, 2).distinctBy { it.x }.size)
        assertEquals(2, positions(1, 2).distinctBy { it.y }.size)
        assertEquals(1, positions(3, 1).distinctBy { it.y }.size)
        assertEquals(3, positions(3, 1).distinctBy { it.x }.size)
    }

    @Test
    fun recipesAndUsesRespectExactIdsAndEveryAlternative() {
        fun stack(name: String) = ItemStack(object : Item(minecraft(name)) {}, 1)
        val a = stack("oak_planks")
        val b = stack("birch_planks")
        val out = stack("stick")
        val recipe = ShapelessRecipe("", null, arrayOf(Ingredient(arrayOf(a, b))), out)
        val row = RecipeDisplay.of(minecraft("stick"), recipe)
        assertEquals(RecipeLookup.RECIPES, lookupKey(KeyCodes.KEY_R))
        assertEquals(RecipeLookup.USES, lookupKey(KeyCodes.KEY_U))
        assertNull(lookupKey(KeyCodes.KEY_Q))
        assertTrue(row.matches(out.item.identifier, RecipeLookup.RECIPES))
        assertFalse(row.matches(out.item.identifier, RecipeLookup.USES))
        assertFalse(row.matches(b.item.identifier, RecipeLookup.RECIPES))
        assertTrue(row.matches(b.item.identifier, RecipeLookup.USES))
        assertTrue("birch_planks" in row.searchText)
    }

    @Test
    fun craftingGridUsesDimensionsForShapedAndCountForShapeless() {
        val ingredients = Array(3) { Ingredient(emptyArray()) }
        val row = ShapedRecipe(3, 1, "", null, ingredients, null)
        assertFalse(CraftingGridTransfer.fits(row, 2))
        assertTrue(CraftingGridTransfer.fits(row, 3))
        assertTrue(CraftingGridTransfer.fits(ShapelessRecipe("", null, ingredients, null), 2))
        assertFalse(CraftingGridTransfer.fits(ShapelessRecipe("", null, ingredients + ingredients, null), 2))
    }
}
