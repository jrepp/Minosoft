/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.test.*

class MachineUpgradesStateTest {
    @Test fun `upgrade inventories detach counts and reject ambiguous or excessive entries`() {
        val id = ResourceLocation.of("test:speed")
        val source = mutableListOf(MachineUpgradeEntry(id, 2, 8))
        val state = MachineUpgradesState(source, MachineGaugeState(1, 20))
        source.clear()
        assertEquals(state.entries.single().installed, 2)
        assertFailsWith<UnsupportedOperationException> { (state.entries as MutableList<MachineUpgradeEntry>).clear() }
        for ((installed, maximum) in listOf(0 to 0, -1 to 8, 9 to 8, 1 to 65)) {
            assertFailsWith<IllegalArgumentException> { MachineUpgradeEntry(id, installed, maximum) }
        }
        for (entries in listOf(emptyList(), List(2) { MachineUpgradeEntry(id, 0, 8) }, List(17) { MachineUpgradeEntry(ResourceLocation.of("test:upgrade_$it"), 0, 8) })) {
            assertFailsWith<IllegalArgumentException> { MachineUpgradesState(entries, MachineGaugeState(0, 20)) }
        }
    }
}
