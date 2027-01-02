/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.recipe.JeiResourceRenderers
import de.bixilon.minosoft.modding.api.recipe.ResourceQuantity
import de.bixilon.minosoft.modding.api.recipe.RecipeResource
import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModInventoryEntry
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.api.ModPackInventorySnapshot
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.expectThrows
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class NeoForgePackInventoryIntegrationTest {
    @Test
    fun `exact source pack publishes common inventory and failed late publication rolls back`() {
        val path = System.getenv("MINOSOFT_NEOFORGE_PACK") ?: throw SkipException("Set MINOSOFT_NEOFORGE_PACK to the pinned reference pack")
        val root = Path.of(path)
        val oxygen = ResourceQuantity(RecipeResource(ResourceLocation.of("mekanism:gas"), ResourceLocation.of("mekanism:oxygen")), 500)
        val native = ModPackInventorySnapshot("native_test", "Native test", "Native", "a".repeat(64),
            listOf(ModInventoryEntry("native_mod", "Native mod", "1", ModAvailability.ADAPTED)))
        ModPackInventory.register(native).use {
            val previous = ModPackInventory.current()
            val assets = ExternalAssetProviders.snapshot()
            val inspected = NeoForgePackPreflight.inspect(root)
            assertEquals(inspected.artifact.sha256, NeoForgePackLoader.ARTIFACT_SHA256)
            assertSame(ModPackInventory.current(), previous)
            assertEquals(ExternalAssetProviders.snapshot(), assets)
            expectThrows(IllegalStateException::class.java) { NeoForgePackLoader.activate(root) }
            assertSame(ModPackInventory.current(), previous)
        }
        assertNull(JeiResourceRenderers.draw(oxygen))
        repeat(2) {
            NeoForgePackLoader.activate(root).use {
                assertEquals(requireNotNull(JeiResourceRenderers.draw(oxygen)).commands.single().y, 8f)
                val inventory = requireNotNull(ModPackInventory.current())
                assertEquals(inventory.sourceName, "NeoForge")
                assertEquals(inventory.mods.single().id, "mekanism")
                assertEquals(inventory.mods.single().version, "10.5.20.41")
                assertEquals(inventory.mods.single().availability, ModAvailability.PARTIAL)
            }
            assertNull(ModPackInventory.current())
            assertNull(JeiResourceRenderers.draw(oxygen))
        }
    }
}
