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

import de.bixilon.minosoft.assets.model.texture.entity.EntityTextureRuntimeEnvironment
import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModInventoryEntry
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.api.ModPackInventorySnapshot
import de.bixilon.minosoft.modding.loader.fabric.FabricContainerScreenExtensions
import de.bixilon.minosoft.modding.loader.fabric.FabricPackLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ExternalPackActivationTest {
    @Test
    fun `old external Fabric handle cannot unload a newly activated pack`() = fixture { root ->
        val first = ExternalPackLoader.activate(root)
        first.close()
        ExternalPackLoader.activate(root).use {
            val inventory = requireNotNull(ModPackInventory.current())
            val activation = requireNotNull(FabricPackLoader.current())
            first.close()
            assertSame(inventory, ModPackInventory.current())
            assertSame(activation, FabricPackLoader.current())
            assertFalse(activation.scope.closed)
            assertTrue(FabricContainerScreenExtensions.registrations().isNotEmpty())
            assertFailsWith<IllegalStateException> { ExternalPackLoader.activate(root) }
            assertSame(inventory, ModPackInventory.current())
        }
        assertClean()
    }

    @Test
    fun `direct Fabric activation also owns its exact lifetime`() = fixture { root ->
        val first = FabricPackLoader.activate(root)
        first.close()
        FabricPackLoader.activate(root).use { second ->
            first.close()
            assertSame(second, FabricPackLoader.current())
        }
        assertClean()
    }

    @Test
    fun `late source publication failure restores unrelated native inventory and permits retry`() = fixture { root ->
        val native = ModPackInventorySnapshot("native_test", "Native", "Native", "a".repeat(64),
            listOf(ModInventoryEntry("native_mod", "Native", "1", ModAvailability.ADAPTED)))
        ModPackInventory.register(native).use {
            val previous = ModPackInventory.current()
            assertFailsWith<IllegalStateException> { ExternalPackLoader.activate(root) }
            assertSame(previous, ModPackInventory.current())
            assertNull(FabricPackLoader.current())
            assertTrue(FabricContainerScreenExtensions.registrations().isEmpty())
            assertTrue(EntityTextureRuntimeEnvironment.loadedMods().isEmpty())
        }
        ExternalPackLoader.activate(root).use { assertEquals("Fabric", ModPackInventory.current()?.sourceName) }
        assertClean()
    }

    @Test
    fun `ambiguous descriptors reject before acquisition and release the reservation`() = fixture { root ->
        val descriptor = root.resolve("metadata/external-modpack.json")
        Files.writeString(descriptor, "{}")
        assertFailsWith<IllegalArgumentException> { ExternalPackLoader.activate(root) }
        assertClean()
        Files.delete(descriptor)
        ExternalPackLoader.activate(root).use { assertEquals("Fabric", ModPackInventory.current()?.sourceName) }
        assertClean()
    }

    private fun assertClean() {
        assertNull(ModPackInventory.current())
        assertNull(FabricPackLoader.current())
        assertTrue(FabricContainerScreenExtensions.registrations().isEmpty())
        assertTrue(EntityTextureRuntimeEnvironment.loadedMods().isEmpty())
    }

    /** Metadata fixture exercises lifecycle; it is not an original-mod gameplay fixture. */
    private fun fixture(test: (Path) -> Unit) {
        val root = Files.createTempDirectory("external-pack-lifetime-")
        try {
            Files.createDirectories(root.resolve("metadata"))
            Files.createDirectories(root.resolve("mods"))
            Files.writeString(root.resolve("metadata/fabric.mod.json"), """{"schemaVersion":1,"id":"lifetime_pack","version":"1.0.0"}""")
            JarOutputStream(Files.newOutputStream(root.resolve("mods/inventory.jar"))).use { jar ->
                jar.putNextEntry(JarEntry("fabric.mod.json"))
                jar.write("""{"schemaVersion":1,"id":"inventorymanagement","version":"1.5.0","environment":"*","entrypoints":{"main":["Main"],"client":["Client"],"modmenu":["Menu"]},"mixins":["one.json","two.json"]}""".toByteArray())
                jar.closeEntry()
            }
            test(root)
        } finally {
            FabricPackLoader.deactivate()
            Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }
}
