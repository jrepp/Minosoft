/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */


package de.bixilon.minosoft.modding.api.item

import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class InventoryActionsTest {
    private val slot = InventorySlot(2, minecraft("generic_9x3"), 4, minecraft("apple"), 3)

    @Test
    fun firstApplicableActionWinsAndUnloadRestoresNextBinding() {
        val key = KeyCodes.KEY_R
        val first = ModRegistrationScope()
        val second = ModRegistrationScope()
        try {
            first.own(InventoryActions.register(minecraft("first"), key, "Inspect", { it.item == slot.item }) { _, _ -> })
            second.own(InventoryActions.register(minecraft("second"), key, "Recipes") { _, _ -> })
            assertEquals(listOf("R · Inspect"), InventoryActions.hints(slot))
            assertEquals(listOf("R · Recipes"), InventoryActions.hints(slot.copy(item = minecraft("dirt"))))
            assertFailsWith<IllegalArgumentException> {
                InventoryActions.register(minecraft("first"), KeyCodes.KEY_U, "Duplicate") { _, _ -> }
            }
            first.close()
            assertEquals(listOf("R · Recipes"), InventoryActions.hints(slot))
        } finally {
            first.close()
            second.close()
        }
        assertEquals(emptyList(), InventoryActions.hints(slot))
    }

    @Test
    fun reservedActionsStayWithTheGame() {
        for (key in listOf(KeyCodes.KEY_E, KeyCodes.KEY_Q, KeyCodes.KEY_F, KeyCodes.KEY_1, KeyCodes.KEY_ESCAPE)) {
            assertFailsWith<IllegalArgumentException> {
                InventoryActions.register(minecraft("reserved"), key, "Reserved") { _, _ -> }
            }
        }
    }
}
