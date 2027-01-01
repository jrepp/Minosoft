/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.Test

class MekanismGasGeneratorConfigurationsTest {
    private fun general(value: String) = "[general.energy_conversion]\nHydrogenEnergyDensity=$value\n".toByteArray()
    private fun tank(value: String) = "[generators.gas_generator]\ntankCapacity=$value\n".toByteArray()
    @Test fun `source-derived capacity uses exact quanta and saturation`() {
        assertEquals(MekanismGasGeneratorConfigurations.energyCapacity(general("\"200.0001\"")), 2_000_001_000L.toBigInteger())
        assertEquals(MekanismGasGeneratorConfigurations.energyCapacity(general("\"18446744073709551615.9999\"")), MekanismGasGeneratorConfigurations.MAX_ENERGY)
        assertEquals(MekanismGasGeneratorConfigurations.fuelCapacity(tank("18000")), 18000L)
    }
    @Test fun `missing invalid and oversized settings reject`() {
        for (value in listOf("200", "\"0\"", "\"NaN\"", "\"1.00001\"", "\"-1\"", "\"18446744073709551616\"")) {
            assertFailsWith<IllegalArgumentException> { MekanismGasGeneratorConfigurations.energyCapacity(general(value)) }
        }
        for (value in listOf("0", "-1", "1.5", "1000000001", "\"18000\"")) {
            assertFailsWith<IllegalArgumentException> { MekanismGasGeneratorConfigurations.fuelCapacity(tank(value)) }
        }
        assertFailsWith<IllegalArgumentException> { MekanismGasGeneratorConfigurations.energyCapacity(ByteArray(65_537)) }
        assertFailsWith<IllegalArgumentException> { MekanismGasGeneratorConfigurations.energyCapacity("[storage]\ngasGenerator=200000".toByteArray()) }
    }
}
