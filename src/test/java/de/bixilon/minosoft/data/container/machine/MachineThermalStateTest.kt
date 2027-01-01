/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MachineThermalStateTest {
    @Test
    fun `signed thermal transfer stays distinct from electrical energy`() {
        val state = MachineThermalState(350.0,-1.5,0.25)
        assertEquals(350.0,state.temperatureKelvin)
        assertEquals(-1.5,state.transferKelvinPerTick)
    }

    @Test
    fun `nonfinite or negative temperatures and nonfinite transfer rates reject`() {
        for (value in listOf(Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { MachineThermalState(value,0.0,0.0) }
            assertFailsWith<IllegalArgumentException> { MachineThermalState(300.0,value,0.0) }
            assertFailsWith<IllegalArgumentException> { MachineThermalState(300.0,0.0,value) }
        }
        assertFailsWith<IllegalArgumentException> { MachineThermalState(-1.0,0.0,0.0) }
    }
}
