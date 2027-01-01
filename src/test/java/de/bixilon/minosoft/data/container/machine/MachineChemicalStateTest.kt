/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.test.*

class MachineChemicalStateTest {
    @Test fun `chemical identity and bounds remain distinct from fluids and energy`() {
        val state=MachineChemicalState("reactant",ResourceLocation.of("test:chemical"),ResourceLocation.of("test:carbon"),20,1000)
        val snapshot=MachineScreenSnapshot(1,chemicals=listOf(state))
        assertTrue(snapshot.tanks.isEmpty()); assertNull(snapshot.energy)
        assertEquals(snapshot.chemicals.single().amount,20L)
        assertFailsWith<IllegalArgumentException> { state.copy(chemical=null) }
        assertFailsWith<IllegalArgumentException> { state.copy(amount=-1) }
        assertFailsWith<IllegalArgumentException> { state.copy(amount=1001) }
        assertFailsWith<IllegalArgumentException> { state.copy(capacity=0) }
        assertFailsWith<IllegalArgumentException> { state.copy(id="Invalid ID") }
        assertFailsWith<IllegalArgumentException> { snapshot.copy(chemicals=listOf(state,state)) }
        assertFailsWith<IllegalArgumentException> { snapshot.copy(chemicals=List(17) { state.copy(id="tank$it") }) }
        assertEquals(state.copy(chemical=null,amount=0).amount,0L)
    }
}
