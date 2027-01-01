/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class ModPackInventoryTest {
    @Test
    fun `publication freezes caller collections and close cannot remove a newer pack`() {
        val notes = mutableListOf("Available processor")
        val mods = mutableListOf(ModInventoryEntry("machine", "Machine", "1", ModAvailability.PARTIAL, notes))
        val candidate = ModPackInventorySnapshot("test_pack", "Test", "Native", "a".repeat(64), mods)
        val first = ModPackInventory.register(candidate)
        try {
            notes.clear(); mods.clear()
            val published = requireNotNull(ModPackInventory.current())
            assertEquals(listOf("Available processor"), published.mods.single().notes)
            assertFailsWith<UnsupportedOperationException> { (published.mods as MutableList).clear() }
            assertFailsWith<IllegalStateException> { ModPackInventory.register(published) }
            assertSame(published, ModPackInventory.current())
            first.close()
            ModPackInventory.register(published.copy(id = "next_pack")).use {
                first.close()
                assertEquals("next_pack", ModPackInventory.current()?.id)
            }
            assertNull(ModPackInventory.current())
        } finally { first.close() }
    }

    @Test
    fun `invalid and oversized inventory never publishes`() {
        val entry = ModInventoryEntry("machine", "Machine", "1", ModAvailability.PARTIAL)
        val valid = ModPackInventorySnapshot("test_pack", "Test", "Native", "a".repeat(64), listOf(entry))
        for (candidate in listOf(
            valid.copy(mods = listOf(entry, entry)),
            valid.copy(mods = List(4097) { entry }),
            valid.copy(fingerprint = "unverified"),
            valid.copy(mods = listOf(entry.copy(notes = List(9) { "note" }))),
            valid.copy(mods = listOf(entry.copy(notes = listOf("x".repeat(513))))),
        )) {
            assertFailsWith<IllegalArgumentException> { ModPackInventory.register(candidate) }
            assertNull(ModPackInventory.current())
        }
    }
}
