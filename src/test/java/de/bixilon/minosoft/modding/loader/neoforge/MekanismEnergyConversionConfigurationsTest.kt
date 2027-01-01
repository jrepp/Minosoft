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
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.math.BigDecimal

class MekanismEnergyConversionConfigurationsTest {
    private fun config(rate: String,disabled: String="false") = "[general.energy_conversion]\nfeConversionRate=\"$rate\"\nblacklistForge=$disabled\n".encodeToByteArray()
    @Test fun `source conversion bounds and permission remain distinct and exact`() {
        assertEquals(BigDecimal("2.0000"),MekanismEnergyConversionConfigurations.decode(config("2")).joulesPerFlux)
        assertEquals(BigDecimal("0.0001"),MekanismEnergyConversionConfigurations.decode(config("0.0001")).joulesPerFlux)
        assertEquals(BigDecimal("10000.0000"),MekanismEnergyConversionConfigurations.decode(config("10000.0000")).joulesPerFlux)
        val disabled=MekanismEnergyConversionConfigurations.decode(config("3.1250","true"))
        assertEquals(BigDecimal("3.1250"),disabled.joulesPerFlux);assertFalse(disabled.forgeEnabled)
        assertTrue(MekanismEnergyConversionConfigurations.decode(config("3.1250")).forgeEnabled)
    }
    @Test fun `missing malformed duplicate excessive and out of range source configs reject`() {
        for(rate in listOf("0","-1","0.00001","10000.0001","NaN","1e2","2.50000","1".repeat(40))) {
            assertFails { MekanismEnergyConversionConfigurations.decode(config(rate)) }
        }
        for(bytes in listOf("[general]".encodeToByteArray(),config("2.5","\"false\""),config("2.5")+"blacklistForge=true\n".encodeToByteArray(),
            config("2.5")+"feConversionRate=\"1\"\n".encodeToByteArray(),"[general.energy_conversion]\nfeConversionRate=2.5\nblacklistForge=false".encodeToByteArray(),ByteArray(65_537))) {
            assertFails { MekanismEnergyConversionConfigurations.decode(bytes) }
        }
    }
}
