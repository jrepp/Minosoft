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

package de.bixilon.minosoft.modding.api.contribution

import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModInventoryEntry
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.api.ModPackInventorySnapshot
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.lifecycle.ModActivationSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class AssetCatalogPublicationTest {
    @Test
    fun `reusing an asset factory does not let an old handle remove its replacement`() {
        val before = ExternalAssetProviders.snapshot()
        val factory: () -> de.bixilon.minosoft.assets.AssetsManager = { error("Not instantiated") }
        val first = ExternalAssetProviders.register("reused-publication-factory", factory)
        first.close()
        ExternalAssetProviders.register("reused-publication-factory", factory).use {
            first.close()
            assertEquals(before.size + 1, ExternalAssetProviders.snapshot().size)
            assertSame(factory, ExternalAssetProviders.snapshot().single { it.owner == "reused-publication-factory" }.create)
        }
        assertEquals(before, ExternalAssetProviders.snapshot())
    }

    private fun catalog() = ModPackInventorySnapshot("publication_test", "Publication", "Native", "a".repeat(64),
        listOf(ModInventoryEntry("native_mod", "Native", "1", ModAvailability.ADAPTED)))

    @Test
    fun `actual service APIs share one activation and withdrawal revision`() {
        val publication = ContributionPublication.shared
        val before = publication.view()
        val assets = ExternalAssetProviders.snapshot(before)
        assertNull(ModPackInventory.current(before))
        val slot = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
        val lease = slot.activate { scope ->
            scope.own(ExternalAssetProviders.register("publication-service") { error("Preparation must not instantiate assets") })
            scope.own(ModPackInventory.register(catalog()))
            assertEquals(assets, ExternalAssetProviders.snapshot())
            assertNull(ModPackInventory.current())
        }
        try {
            val view = publication.view()
            assertEquals(before.revision + 1, view.revision)
            assertEquals(assets.size + 1, ExternalAssetProviders.snapshot(view).size)
            assertEquals("publication_test", ModPackInventory.current(view)?.id)
            assertEquals(assets, ExternalAssetProviders.snapshot(before))
            assertNull(ModPackInventory.current(before))
        } finally { lease.close() }
        assertEquals(before.revision + 2, publication.view().revision)
        assertEquals(assets, ExternalAssetProviders.snapshot())
        assertNull(ModPackInventory.current())
    }

    @Test
    fun `late inventory collision never exposes candidate assets and preserves native catalog`() {
        val publication = ContributionPublication.shared
        val assets = ExternalAssetProviders.snapshot()
        ModPackInventory.register(catalog()).use {
            val before = publication.view()
            val inventory = ModPackInventory.current(before)
            val slot = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
            assertFailsWith<IllegalStateException> {
                slot.activate { scope ->
                    scope.own(ExternalAssetProviders.register("rejected-publication-service") { error("Not instantiated") })
                    assertEquals(assets, ExternalAssetProviders.snapshot())
                    scope.own(ModPackInventory.register(catalog()))
                }
            }
            assertEquals(before.revision, publication.view().revision)
            assertEquals(assets, ExternalAssetProviders.snapshot())
            assertSame(inventory, ModPackInventory.current())
        }
    }

    @Test
    fun `cleanup failure still withdraws both published services together`() {
        val publication = ContributionPublication.shared
        val assets = ExternalAssetProviders.snapshot()
        val slot = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
        val failure = IllegalArgumentException("independent resource cleanup")
        val lease = slot.activate { scope ->
            scope.own(ExternalAssetProviders.register("failed-cleanup-publication-service") { error("Not instantiated") })
            scope.own(ModPackInventory.register(catalog()))
            scope.own(AutoCloseable { throw failure })
        }
        val active = publication.view()
        assertSame(failure, assertFailsWith<IllegalArgumentException> { lease.close() })
        assertEquals(active.revision + 1, publication.view().revision)
        assertEquals(assets, ExternalAssetProviders.snapshot())
        assertNull(ModPackInventory.current())
        assertEquals(assets.size + 1, ExternalAssetProviders.snapshot(active).size)
        assertEquals("publication_test", ModPackInventory.current(active)?.id)
        assertFailsWith<IllegalStateException> { slot.activate {} }
    }
}
