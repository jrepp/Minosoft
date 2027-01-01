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

class MekanismFluidTankContentsTest {
    private fun stored(amount: Any, index: Any = 0.toByte(), fluid: String = "minecraft:water"): Map<String, Any> =
        mapOf("neoforge:attachments" to mapOf("mekanism:fluid_tanks" to listOf(mapOf("Tank" to index, "stored" to mapOf("FluidName" to fluid, "Amount" to amount)))))

    @Test
    fun `source attachment preserves volume and upstream height stages`() {
        val half = requireNotNull(MekanismFluidTankContents.read(stored(16_000)))
        assertEquals("minecraft:water", half.fluid)
        assertEquals(16_000, half.amount)
        assertEquals(0.49958768f, half.top(32_000), 0.0000001f)
        assertEquals(0.8757127f, half.top(16_000), 0.0000001f)
        assertEquals(half.top(16_000), half.top(8_000)) // upstream clamps overfilled saved attachments
        assertNull(MekanismFluidTankContents.read(emptyMap()))
        assertNull(MekanismFluidTankContents.read(stored(0)))
        assertNull(MekanismFluidTankContents.read(stored(1, fluid = "minecraft:empty")))
    }

    @Test
    fun `malformed indices amounts and identities reject without coercion`() {
        for (amount in listOf(-1, 1.5, "1000", Long.MAX_VALUE)) assertFails { MekanismFluidTankContents.read(stored(amount)) }
        for (index in listOf(1, -1, 0.0, "0")) assertFails { MekanismFluidTankContents.read(stored(1000, index)) }
        assertFails { MekanismFluidTankContents.read(stored(1000, fluid = "Not a fluid")) }
        assertFails { MekanismFluidTankContents.read(mapOf("neoforge:attachments" to mapOf("mekanism:fluid_tanks" to List(2) { emptyMap<String, Any>() }))) }
    }

    @Test
    fun `tier config validates every capacity including custom server sizes`() {
        fun config(value: String) = ("[tier.fluid_tanks]\n" + listOf("basic", "advanced", "elite", "ultimate", "creative").joinToString("\n") { "${it}Storage=$value" }).encodeToByteArray()
        assertEquals(5, MekanismFluidTankConfigurations.decode(config("7001")).size)
        assertEquals(7001, MekanismFluidTankConfigurations.decode(config("7001"))["basic"])
        assertEquals(Int.MAX_VALUE, MekanismFluidTankConfigurations.decode(config("2147483647"))["creative"])
        for (bad in listOf("0", "-1", "2147483648", "1.5", "\"32000\"")) assertFails { MekanismFluidTankConfigurations.decode(config(bad)) }
        assertFails { MekanismFluidTankConfigurations.decode(config("1") + "\nbasicStorage=2".encodeToByteArray()) }
        assertFails { MekanismFluidTankConfigurations.decode("[tier.fluid_tanks]\nbasicStorage=1".encodeToByteArray()) }
        assertFails { MekanismFluidTankConfigurations.decode(ByteArray(65_537)) }
    }
}
