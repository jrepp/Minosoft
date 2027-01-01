/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.debug

import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModInventoryEntry
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.api.ModPackInventorySnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModInventoryCaptureTest {
    @Test
    fun `common inventory paginates and distinguishes an inactive pack`() {
        val empty = ModInventoryCapture.capture(DebugJson.MAPPER.createObjectNode())
        assertFalse(empty.path("active").asBoolean())
        assertTrue(empty.path("pack").isNull)
        val entries = List(137) { ModInventoryEntry("mod_$it", "Mod $it", "1", ModAvailability.PARTIAL) }
        ModPackInventory.register(ModPackInventorySnapshot("native_test", "Test", "Native", "a".repeat(64), entries)).use {
            val first = ModInventoryCapture.capture(DebugJson.MAPPER.readTree("""{"limit":2}"""))
            assertEquals(2, first.path("returned").asInt())
            assertTrue(first.path("hasMore").asBoolean())
            assertEquals("partial", first.path("mods")[0].path("availability").asText())
            val last = ModInventoryCapture.capture(DebugJson.MAPPER.readTree("""{"offset":128,"limit":128}"""))
            assertEquals(9, last.path("returned").asInt())
            assertFalse(last.path("hasMore").asBoolean())
            assertEquals(137, last.path("total").asInt())
        }
        assertFalse(ModInventoryCapture.capture(DebugJson.MAPPER.createObjectNode()).path("active").asBoolean())
    }

    @Test
    fun `invalid pagination is rejected without coercion`() {
        for (json in listOf("[]", """{"limit":0}""", """{"limit":129}""", """{"offset":-1}""",
            """{"limit":1.5}""", """{"limit":"2"}""", """{"unknown":1}""")) {
            assertFailsWith<DebugOperationException> { ModInventoryCapture.capture(DebugJson.MAPPER.readTree(json)) }
        }
        assertEquals(DebugOperationDescriptor.Effect.READ_ONLY, ModInventoryCapture.DESCRIPTOR.effect())
        assertEquals(DebugOperationDescriptor.OwnerThread.IMMUTABLE_SNAPSHOT, ModInventoryCapture.DESCRIPTOR.ownerThread())
    }
}
