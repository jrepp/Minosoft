/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.modding.loader.external

import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureRuntimeEnvironment
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.loader.fabric.FabricPackLoader
import de.bixilon.minosoft.modding.loader.fabric.FabricRendererRegistry
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

/** Original artifact lifecycle acceptance, without loading upstream Java or a graphics context. */
class ExternalPackFormatLifecycleIntegrationTest {
    @Test
    fun `Fabric NeoForge Fabric activation preserves active state and rejects stale leases`() {
        val fabricRoot = Path.of(System.getenv("MINOSOFT_REFERENCE_FABRIC_PACK")
            ?: throw SkipException("Set MINOSOFT_REFERENCE_FABRIC_PACK to the prepared DH-Bliss Fabric pack"))
        val neoForgeRoot = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the pinned two-module pack"))
        assertNull(ModPackInventory.current())
        val assets = ExternalAssetProviders.snapshot()
        val renderers = FabricRendererRegistry.registrations()
        val loadedMods = EntityTextureRuntimeEnvironment.loadedMods()

        val first = ExternalPackLoader.activate(fabricRoot)
        first.use {
            val inventory = requireNotNull(ModPackInventory.current())
            assertEquals(inventory.sourceName, "Fabric")
            assertTrue(inventory.mods.map { it.id }.containsAll(listOf("sodium", "iris", "distanthorizons")))
            assertTrue(FabricRendererRegistry.registrations().size > renderers.size)
        }
        assertEquals(ExternalAssetProviders.snapshot(), assets)
        assertEquals(FabricRendererRegistry.registrations(), renderers)
        assertEquals(EntityTextureRuntimeEnvironment.loadedMods(), loadedMods)

        val second = ExternalPackLoader.activate(neoForgeRoot)
        second.use {
            val inventory = requireNotNull(ModPackInventory.current())
            val neoAssets = ExternalAssetProviders.snapshot()
            assertEquals(inventory.sourceName, "NeoForge")
            assertEquals(inventory.mods.map { it.id }.toSet(), setOf("mekanism", "mekanismgenerators"))
            assertEquals(neoAssets.size, assets.size + 2)
            first.close()
            expectThrows(IllegalStateException::class.java) { ExternalPackLoader.activate(fabricRoot) }
            // A direct source call reaches late inventory publication and must roll back its other contributions.
            expectThrows(IllegalStateException::class.java) { FabricPackLoader.activate(fabricRoot) }
            assertSame(ModPackInventory.current(), inventory)
            assertEquals(ExternalAssetProviders.snapshot(), neoAssets)
            assertNull(FabricPackLoader.current())
            assertEquals(FabricRendererRegistry.registrations(), renderers)
            assertEquals(EntityTextureRuntimeEnvironment.loadedMods(), loadedMods)
        }
        assertEquals(ExternalAssetProviders.snapshot(), assets)

        ExternalPackLoader.activate(fabricRoot).use {
            val inventory = requireNotNull(ModPackInventory.current())
            assertEquals(inventory.sourceName, "Fabric")
            second.close()
            first.close()
            assertSame(ModPackInventory.current(), inventory)
            assertFalse(requireNotNull(FabricPackLoader.current()).scope.closed)
            assertTrue(FabricRendererRegistry.registrations().size > renderers.size)
        }
        assertNull(ModPackInventory.current())
        assertNull(FabricPackLoader.current())
        assertEquals(ExternalAssetProviders.snapshot(), assets)
        assertEquals(FabricRendererRegistry.registrations(), renderers)
        assertEquals(EntityTextureRuntimeEnvironment.loadedMods(), loadedMods)
    }
}
