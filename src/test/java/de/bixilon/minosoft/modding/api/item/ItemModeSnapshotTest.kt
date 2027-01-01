/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.item

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.test.*

class ItemModeSnapshotTest {
    @Test fun `mode declarations freeze choices and reject ambiguous or excessive menus`() {
        val id=ResourceLocation.of("test:first")
        val choices=mutableListOf(ItemModeChoice(id,"First"))
        val state=ItemModeSnapshot("Tool mode",id,choices);choices.clear()
        assertEquals(1,state.choices.size)
        assertFailsWith<UnsupportedOperationException> { (state.choices as MutableList).clear() }
        assertFailsWith<IllegalArgumentException> { ItemModeSnapshot("Tool",id,emptyList()) }
        assertFailsWith<IllegalArgumentException> { ItemModeSnapshot("Tool",id,List(33) { ItemModeChoice(id,"First") }) }
        assertFailsWith<IllegalArgumentException> { ItemModeSnapshot("Tool",id,List(2) { ItemModeChoice(id,"First") }) }
        assertFailsWith<IllegalArgumentException> { ItemModeSnapshot("Tool",ResourceLocation.of("test:absent"),state.choices) }
        assertFailsWith<IllegalArgumentException> { ItemModeChoice(id,"x".repeat(129)) }
    }
}
