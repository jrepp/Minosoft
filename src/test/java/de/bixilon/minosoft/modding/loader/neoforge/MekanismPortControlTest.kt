/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.modding.api.energy.EnergyUnits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class MekanismPortControlTest {
    @Test
    fun `source data types normalize precisely and incomplete or unsupported data stays unavailable`() {
        assertEquals(listOf(MachinePortMode.DISABLED, MachinePortMode.INPUT, MachinePortMode.OUTPUT,
            MachinePortMode.BIDIRECTIONAL, MachinePortMode.INPUT, MachinePortMode.DISABLED),
            MekanismPortControl.configuration(intArrayOf(0, 1, 4, 7, 1, 0))?.modes)
        assertEquals(EnergyUnits.ELECTRICAL,MekanismPortControl.configuration(intArrayOf(0,1,4,7,1,0))?.domain)
        for (size in listOf(0, 1, 5, 7)) assertNull(MekanismPortControl.configuration(IntArray(size)))
        for (type in listOf(-1, 2, 3, 5, 6, 8, 9, 10, Int.MAX_VALUE)) {
            assertNull(MekanismPortControl.configuration(intArrayOf(type, 0, 0, 0, 0, 0)))
        }
    }

    @Test
    fun `host configuration is immutable and bounded`() {
        val input = MutableList(6) { MachinePortMode.INPUT }
        val state = MachinePortConfiguration(EnergyUnits.ELECTRICAL, input)
        input[0] = MachinePortMode.OUTPUT
        assertEquals(MachinePortMode.INPUT, state.modes[0])
        assertFailsWith<UnsupportedOperationException> { (state.modes as MutableList)[0] = MachinePortMode.OUTPUT }
        assertFailsWith<IllegalArgumentException> { MachinePortConfiguration(EnergyUnits.ELECTRICAL, emptyList()) }
    }
}
