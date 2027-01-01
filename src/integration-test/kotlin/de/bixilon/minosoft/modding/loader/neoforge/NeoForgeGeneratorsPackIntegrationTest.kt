/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.commands.parser.factory.ExternalArgumentDecoders
import de.bixilon.minosoft.recipes.ExternalRecipeContributions
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.ExternalIngredientDecoders
import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.modding.runtime.content.ContentPlacementRules
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.loader.external.ExternalPackLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.assertFalse
import org.testng.Assert.expectThrows
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class NeoForgeGeneratorsPackIntegrationTest {
    @Test
    fun `exact two module asset and catalog preparation is invisible until one publication`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the exact prepared two-module pack"))
        val target = NeoForgePackPreflight.inspect(root)
        val publication = ContributionPublication.shared
        val before = publication.view()
        val assets = ExternalAssetProviders.snapshot(before)
        fun protocols(view: ContributionPublication.View): List<Any> = listOf(ConfigurationPayloadHandlers.owners(view),
            ClientPayloadChannels.registrations(view),ExternalArgumentDecoders.registry.owners(view),
            ExternalRecipeDecoders.registry.owners(view),ExternalIngredientDecoders.registry.owners(view),ExternalRecipeContributions.registry.owners(view))
        val protocolBefore = protocols(before)
        assertNull(ModPackInventory.current(before))
        val cube = ResourceLocation.of("mekanism:basic_energy_cube")
        val rawObj=mapOf<String,Any>("loader" to "neoforge:obj","model" to "test:models/absent.obj")
        fun normalizeObj()=BlockModelContributions.normalize("1.20.4",de.bixilon.minosoft.assets.TestAssetsManager,
            ResourceLocation.of("test:models/probe.json"),rawObj)
        org.testng.Assert.assertSame(normalizeObj(),rawObj)
        var owned: AutoCloseable? = null
        try {
            Executors.newSingleThreadExecutor().use { observer ->
                publication.prepare {
                    owned = ExternalPackLoader.activate(root)
                    org.testng.Assert.assertSame(normalizeObj(),rawObj)
                    org.testng.Assert.assertSame(normalizeObj(),rawObj)
        assertEquals(protocols(publication.view()),protocolBefore)
                    assertNull(ModPackInventory.current())
                    assertEquals(ExternalAssetProviders.snapshot(), assets)
                    assertFalse(ItemModelContributions.contains(cube))
                    assertFalse(BlockModelContributions.contains(cube))
                    assertFalse(ContentBlockEntities.contains(cube))
                    assertFalse(ContentPlacementRules.contains(cube))
                    observer.submit {
                        val view = publication.view()
                        assertEquals(protocols(view),protocolBefore)
                        assertEquals(view.revision, before.revision)
                        assertNull(ModPackInventory.current(view))
                        assertEquals(ExternalAssetProviders.snapshot(view), assets)
                        assertFalse(ItemModelContributions.contains(cube, view))
                        assertFalse(BlockModelContributions.contains(cube, view))
                        assertFalse(ContentBlockEntities.contains(cube, view))
                        assertFalse(ContentPlacementRules.contains(cube, view))
                    }.get(5, TimeUnit.SECONDS)
                }
            }
            val active = publication.view()
            org.testng.Assert.expectThrows(java.io.FileNotFoundException::class.java) { normalizeObj() }
            assertEquals(active.revision, before.revision + 1)
            assertEquals(ConfigurationPayloadHandlers.owners(active).size,ConfigurationPayloadHandlers.owners(before).size + 2)
            assertEquals(ExternalRecipeContributions.registry.owners(active).size,ExternalRecipeContributions.registry.owners(before).size + 1)
            assertEquals(ExternalArgumentDecoders.registry.owners(active).size,ExternalArgumentDecoders.registry.owners(before).size + 1)
            assertEquals(ExternalRecipeDecoders.registry.owners(active).size,ExternalRecipeDecoders.registry.owners(before).size + 1)
            assertEquals(ExternalIngredientDecoders.registry.owners(active).size,ExternalIngredientDecoders.registry.owners(before).size + 1)
            assertEquals(ClientPayloadChannels.registrations(active).values.sumOf { it.size },ClientPayloadChannels.registrations(before).values.sumOf { it.size } + 3)
            assertEquals(protocols(before),protocolBefore)
            assertEquals(ExternalAssetProviders.snapshot(active).size, assets.size + target.sources.size + if(target.loaderAssets==null) 0 else 1)
            assertEquals(requireNotNull(ModPackInventory.current(active)).mods.map { it.id }.toSet(), setOf("mekanism", "mekanismgenerators"))
            assertNull(ModPackInventory.current(before))
            assertEquals(ExternalAssetProviders.snapshot(before), assets)
            assertTrue(ItemModelContributions.contains(cube, active))
            assertTrue(BlockModelContributions.contains(cube, active))
            assertTrue(ContentBlockEntities.contains(cube, active))
            assertTrue(ContentPlacementRules.contains(cube, active))
        } finally { owned?.close() }
        org.testng.Assert.assertSame(normalizeObj(),rawObj)
        assertEquals(protocols(publication.view()),protocolBefore)
        assertNull(ModPackInventory.current())
        assertEquals(ExternalAssetProviders.snapshot(), assets)
        assertFalse(ItemModelContributions.contains(cube))
        assertFalse(BlockModelContributions.contains(cube))
        assertFalse(ContentBlockEntities.contains(cube))
        assertFalse(ContentPlacementRules.contains(cube))
    }

    @Test
    fun `normal external edge owns exact NeoForge activation and rejects overlap without mutation`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the exact prepared two-module pack"))
        val previous = ExternalAssetProviders.snapshot()
        val first = ExternalPackLoader.activate(root)
        first.close()
        ExternalPackLoader.activate(root).use {
            val inventory = requireNotNull(ModPackInventory.current())
            val activeAssets = ExternalAssetProviders.snapshot()
            first.close()
            assertSame(ModPackInventory.current(), inventory)
            assertEquals(ExternalAssetProviders.snapshot(), activeAssets)
            expectThrows(IllegalStateException::class.java) { ExternalPackLoader.activate(root) }
            expectThrows(IllegalStateException::class.java) { NeoForgePackLoader.activate(root) }
            assertSame(ModPackInventory.current(), inventory)
            assertEquals(ExternalAssetProviders.snapshot(), activeAssets)
        }
        assertNull(ModPackInventory.current())
        assertEquals(ExternalAssetProviders.snapshot(), previous)
    }

    @Test
    fun `exact two artifact pack validates dependencies and owns both asset and inventory contributions`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the exact prepared two-module pack"))
        val previous = ExternalAssetProviders.snapshot()
        val target = NeoForgePackPreflight.inspect(root)
        assertEquals(target.sources.size, 2)
        assertTrue(target.content.blocks.single { it.id == "mekanism:energized_smelter" }.consumesInteraction)
        assertTrue(target.content.blocks.single { it.id == "mekanismgenerators:solar_generator" }.consumesInteraction)
        assertEquals(target.content.blocks.size, 228)
        assertEquals(target.content.items.size, 414)
        assertEquals(target.catalog.blocks.sumOf { it.states.size }, 29360)
        assertEquals(target.sources.map { it.artifact.mods.single().id }.toSet(), setOf("mekanism", "mekanismgenerators"))
        assertEquals(ExternalAssetProviders.snapshot(), previous)
        repeat(2) {
            NeoForgePackLoader.activate(root).use {
                assertEquals(requireNotNull(ModPackInventory.current()).mods.map { it.id }.toSet(), setOf("mekanism", "mekanismgenerators"))
                assertEquals(ExternalAssetProviders.snapshot().size, previous.size + target.sources.size + if(target.loaderAssets==null) 0 else 1)
            }
            assertNull(ModPackInventory.current())
            assertEquals(ExternalAssetProviders.snapshot(), previous)
        }
        val temporary = Files.createTempDirectory("neoforge-missing-generator-")
        try {
            Files.createDirectories(temporary.resolve("metadata"))
            Files.createDirectories(temporary.resolve("mods"))
            for (name in listOf("external-modpack.json", "registry-snapshot.json")) {
                Files.copy(root.resolve("metadata/$name"), temporary.resolve("metadata/$name"))
            }
            target.loaderAssets?.let { source ->
                Files.createDirectories(temporary.resolve("loader"))
                Files.copy(source,temporary.resolve("loader").resolve(source.fileName))
            }
            val core = target.sources.single { it.artifact.mods.single().id == "mekanism" }
            Files.createLink(temporary.resolve("mods/core.jar"), core.path)
            expectThrows(IllegalArgumentException::class.java) { NeoForgePackPreflight.inspect(temporary) }
            Files.createLink(temporary.resolve("mods/not-a-generator.jar"), core.path)
            expectThrows(IllegalArgumentException::class.java) { NeoForgePackPreflight.inspect(temporary) }
            assertEquals(ExternalAssetProviders.snapshot(), previous)
        } finally {
            Files.walk(temporary).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }

    }
}
