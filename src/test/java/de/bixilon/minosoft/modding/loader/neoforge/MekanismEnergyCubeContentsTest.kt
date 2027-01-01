/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import java.math.BigInteger
import kotlin.test.*

class MekanismEnergyCubeContentsTest {
    private fun nbt(value: Any, index: Any = 0) = mapOf("neoforge:attachments" to mapOf("mekanism:energy_containers" to listOf(mapOf("Container" to index,"stored" to value))))

    @Test
    fun `canonical attachments preserve unsigned fractional energy and bounded opacity`() {
        assertEquals(BigInteger.ZERO,MekanismEnergyCubeContents.stored(emptyMap()))
        assertEquals(12341250L.toBigInteger(),MekanismEnergyCubeContents.stored(nbt("1234.1250")))
        val maximum = "184467440737095516159999".toBigInteger()
        assertEquals(maximum,MekanismEnergyCubeContents.stored(nbt("18446744073709551615.9999")))
        val capacity = 40000000000L.toBigInteger()
        assertEquals(.5f,MekanismEnergyCubeContents.scale(nbt("2000000"),capacity))
        assertEquals(1f,MekanismEnergyCubeContents.scale(nbt("6000000"),capacity))
        assertEquals(0f,MekanismEnergyCubeContents.scale(nbt("0"),capacity))
        assertEquals(1f,MekanismEnergyCubeContents.scale(nbt("18446744073709551615.9999"),maximum))
    }

    @Test
    fun `malformed attachment shapes quantities indices and capacities reject`() {
        for (value in listOf<Any>(-1,1.0,"-1","NaN","Infinity","1e6","1.00001","18446744073709551616","1".repeat(100))) {
            assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeContents.stored(nbt(value)) }
        }
        for (index in listOf<Any>(1,-1,0.0,"0")) assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeContents.stored(nbt("1",index)) }
        for (value in listOf<Any>(1,listOf(1),List(2) { mapOf("Container" to 0,"stored" to "1") })) {
            assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeContents.stored(mapOf("neoforge:attachments" to mapOf("mekanism:energy_containers" to value))) }
        }
        assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeContents.scale(nbt("1"),BigInteger.ZERO) }
        assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeContents.scale(nbt("1"),BigInteger.ONE.shiftLeft(128)) }
    }
}
