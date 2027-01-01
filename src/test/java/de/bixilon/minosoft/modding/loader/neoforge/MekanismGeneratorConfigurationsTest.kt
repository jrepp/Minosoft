/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class MekanismGeneratorConfigurationsTest {
    private fun config(value: String) = "[storage]\nsolarGenerator=$value\n".encodeToByteArray()

    @Test
    fun `server solar capacity preserves exact fractional units`() {
        assertEquals(960_000_000L, MekanismGeneratorConfigurations.solarCapacity(config("\"96000\"")))
        assertEquals(960_001_250L, MekanismGeneratorConfigurations.solarCapacity(config("\"96000.1250\"")))
        assertEquals(1L, MekanismGeneratorConfigurations.solarCapacity(config("\"0.0001\"")))
    }

    @Test
    fun `missing ambiguous oversized and unrepresentable capacities reject`() {
        for (value in listOf("0", "96000", "\"0\"", "\"-1\"", "\"NaN\"", "\"1e5\"", "\"1.00001\"", "\"999999999999999999\"")) {
            assertFails(value) { MekanismGeneratorConfigurations.solarCapacity(config(value)) }
        }
        assertFails { MekanismGeneratorConfigurations.solarCapacity("[storage]\n".encodeToByteArray()) }
        assertFails { MekanismGeneratorConfigurations.solarCapacity(config("\"1\"") + "solarGenerator=\"2\"\n".encodeToByteArray()) }
        assertFails { MekanismGeneratorConfigurations.solarCapacity(ByteArray(65_537)) }
    }
    @Test
    fun `advanced solar capacity is source configured and supports unsigned maximum`() {
        fun advanced(value: String) = "[storage]\nadvancedSolarGenerator=$value\n".encodeToByteArray()
        assertEquals(2_000_000_000L.toBigInteger(), MekanismGeneratorConfigurations.advancedSolarCapacity(advanced("\"200000\"")))
        assertEquals(java.math.BigInteger("184467440737095516159999"), MekanismGeneratorConfigurations.advancedSolarCapacity(advanced("\"18446744073709551615.9999\"")))
        assertEquals(null, MekanismGeneratorConfigurations.advancedSolarCapacity(config("\"96000\"")))
        for (value in listOf("200000", "\"0\"", "\"-1\"", "\"1e3\"", "\"1.00001\"", "\"18446744073709551616\"")) {
            assertFails(value) { MekanismGeneratorConfigurations.advancedSolarCapacity(advanced(value)) }
        }
        assertFails { MekanismGeneratorConfigurations.advancedSolarCapacity(advanced("\"1\"") + "advancedSolarGenerator=\"2\"\n".encodeToByteArray()) }
        assertFails { MekanismGeneratorConfigurations.advancedSolarCapacity(ByteArray(65_537)) }
    }

}
