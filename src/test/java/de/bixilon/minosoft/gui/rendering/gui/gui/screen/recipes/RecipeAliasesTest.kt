/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.recipe.RecipeAliases
import mezz.jei.api.registration.IModInfoRegistration
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class RecipeAliasesTest {
    private val owner = minecraft("registration_test")
    private fun matches(query: String): Boolean {
        val source = ResourceLocation.of("example:sample")
        return RecipeQuery(query).matches(ingredientSearchText(minecraft("paper"), source, null), source.namespace)
    }

    @Test
    fun bothUpstreamOverloadsRetireTogether() {
        lateinit var retained: IModInfoRegistration
        RecipeAliases.registerModInfo(owner) { registration ->
            retained = registration
            registration.addModAliases("example", "Short", "Other")
            registration.addModAliases("example", listOf("Display name"))
        }.use {
            assertTrue(matches("@short @other @display name sample"))
            assertFailsWith<IllegalStateException> { retained.addModAliases("example", "late") }
        }
        assertFalse(matches("@short"))
    }

    @Test
    fun badRegistrationDoesNotPublishPartialResults() {
        assertFailsWith<IllegalArgumentException> {
            RecipeAliases.registerModInfo(minecraft("failed")) {
                it.addModAliases("example", "hidden")
                it.addModAliases("example", "invalid@name")
            }
        }
        assertFalse(matches("@hidden"))
    }
}
