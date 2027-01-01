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
import java.math.BigInteger

class MekanismEnergyCubeConfigurationsTest {
    private fun config(value: String = "4000000") = "[tier.energy_cubes]\n" + listOf("basic", "advanced", "elite", "ultimate", "creative").joinToString("\n") {
        "${it}Storage=\"$value\"\n${it}Output=\"$value\""
    }

    @Test
    fun `source unsigned maximum and four fractional digits remain exact`() {
        val decoded = MekanismEnergyCubeConfigurations.decode(config("18446744073709551615.9999").encodeToByteArray())
        assertEquals(BigInteger("184467440737095516159999"), decoded.getValue("creative").capacity)
        assertEquals(decoded.getValue("creative").capacity, decoded.getValue("creative").output)
        assertEquals(BigInteger.ONE, MekanismEnergyCubeConfigurations.decode(config("0.0001").encodeToByteArray()).getValue("basic").capacity)
    }

    @Test
    fun `missing duplicate nonpositive wrong type oversized and out of source range configs reject`() {
        for (value in listOf("0", "-1", "NaN", "1e3", "1.00001", "18446744073709551616", "1".repeat(40))) {
            assertFails { MekanismEnergyCubeConfigurations.decode(config(value).encodeToByteArray()) }
        }
        assertFails { MekanismEnergyCubeConfigurations.decode("[tier.energy_cubes]".encodeToByteArray()) }
        assertFails { MekanismEnergyCubeConfigurations.decode(config().replace("\"4000000\"", "4000000").encodeToByteArray()) }
        assertFails { MekanismEnergyCubeConfigurations.decode((config() + "\nbasicStorage=\"1\"").encodeToByteArray()) }
        assertFails { MekanismEnergyCubeConfigurations.decode(ByteArray(65_537)) }
    }
}
