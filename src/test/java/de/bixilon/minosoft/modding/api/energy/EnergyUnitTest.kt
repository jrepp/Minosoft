/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.energy

import java.math.BigInteger
import kotlin.test.*

class EnergyUnitTest {
    @Test fun `quantum equality reduces exact rational declarations without guessing compatibility`() {
        val quantum=EnergyUnits.jouleQuanta(4)
        val equivalent=EnergyUnit(EnergyUnits.ELECTRICAL,EnergyUnits.JOULE,2.toBigInteger(),20000.toBigInteger())
        assertEquals(quantum,equivalent); assertEquals(quantum.hashCode(),equivalent.hashCode())
        assertEquals(BigInteger.ONE,quantum.numerator); assertEquals(10000.toBigInteger(),quantum.denominator)
        assertNotEquals(quantum,EnergyUnits.jouleQuanta(0))
    }
    @Test fun `zero negative oversized and excessive precision declarations reject before allocation`() {
        for (invalid in listOf(BigInteger.ZERO,(-1).toBigInteger(),BigInteger.ONE.shiftLeft(128))) {
            assertFailsWith<IllegalArgumentException> { EnergyUnit(EnergyUnits.ELECTRICAL,EnergyUnits.JOULE,invalid,BigInteger.ONE) }
            assertFailsWith<IllegalArgumentException> { EnergyUnit(EnergyUnits.ELECTRICAL,EnergyUnits.JOULE,BigInteger.ONE,invalid) }
        }
        assertFailsWith<IllegalArgumentException> { EnergyUnits.jouleQuanta(-1) }
        assertFailsWith<IllegalArgumentException> { EnergyUnits.jouleQuanta(Int.MAX_VALUE) }
    }
}
