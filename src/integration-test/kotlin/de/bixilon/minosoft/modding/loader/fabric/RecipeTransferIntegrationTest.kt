/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.modding.api.recipe.RecipeTransferContext
import de.bixilon.minosoft.modding.api.recipe.RecipeTransferHandler
import de.bixilon.minosoft.modding.api.recipe.RecipeTransfers
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.packets.c2s.play.recipe.CraftingRecipeC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

class RecipeTransferIntegrationTest {
    @Test
    fun transferPreservesExactNameAndDoesNotRetryThrowingHandler() {
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val gui = GuiRenderTestUtil.create()
        gui::session.forceSet(session)
        val recipe = ShapelessRecipe("", null, emptyArray(), null)
        val first = minecraft("first")
        val recipes = session.registries.recipes
        recipes.add(null, first, recipe)
        recipes.add(null, minecraft("second"), recipe)
        val actual = PlayOutByteBuffer(session).apply { CraftingRecipeC2SP(3, recipe, true, first).write(this) }
        val expected = PlayOutByteBuffer(session).apply {
            writeByte(3)
            writeResourceLocation(first)
            writeBoolean(true)
        }
        assertEquals(actual.toArray(), expected.toArray())
        val context = RecipeTransferContext(gui, recipe, first)
        val calls = mutableListOf<String>()
        fun handler(name: String) = object : RecipeTransferHandler {
            override fun supports(context: RecipeTransferContext) = context.recipe === recipe
            override fun transfer(context: RecipeTransferContext): Boolean {
                calls += name
                if (name == "broken") error("Simulate failure after sending")
                return true
            }
        }
        RecipeTransfers.register("broken", handler("broken")).use {
            RecipeTransfers.register("second", handler("second")).use {
                assertTrue(RecipeTransfers.supported(context))
                assertFalse(RecipeTransfers.transfer(context))
                assertEquals(calls, listOf("broken"))
                assertTrue(RecipeTransfers.transfer(context))
                assertEquals(calls, listOf("broken", "second"))
            }
        }
    }
}
