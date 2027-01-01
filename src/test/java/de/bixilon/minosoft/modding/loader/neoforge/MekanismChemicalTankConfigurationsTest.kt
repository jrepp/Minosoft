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
import kotlin.test.assertNull

class MekanismChemicalTankConfigurationsTest {
    private fun config(value: String) = ("[tier.chemical_tanks]\n" + listOf("basic","advanced","elite","ultimate","creative").joinToString("\n") { "${it}Storage=$value" }).encodeToByteArray()
    @Test fun `signed wide capacities retain original precision and custom server sizes`() {
        assertEquals(5,MekanismChemicalTankConfigurations.decode(config("70001")).size)
        assertEquals(70001L,MekanismChemicalTankConfigurations.decode(config("70001"))["basic"])
        for(literal in listOf(Long.MAX_VALUE.toString(),"9_223_372_036_854_775_807","0x7fff_ffff_ffff_ffff")) assertEquals(Long.MAX_VALUE,MekanismChemicalTankConfigurations.decode(config(literal))["creative"])
    }
    @Test fun `invalid capacities duplicate fields and oversized documents reject atomically`() {
        for(value in listOf("0","-1","9223372036854775808","1.5","\"64000\"")) assertFails { MekanismChemicalTankConfigurations.decode(config(value)) }
        assertFails { MekanismChemicalTankConfigurations.decode(config("1")+"\nbasicStorage=2".encodeToByteArray()) }
        assertFails { MekanismChemicalTankConfigurations.decode("[tier.chemical_tanks]\nbasicStorage=1".encodeToByteArray()) }
        assertFails { MekanismChemicalTankConfigurations.decode(ByteArray(65537)) }
    }
}
