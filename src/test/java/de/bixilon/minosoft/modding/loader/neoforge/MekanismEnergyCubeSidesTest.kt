/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class MekanismEnergyCubeSidesTest {
    @Test
    fun `source defaults expose front output and creative outputs on every side`() {
        assertContentEquals(intArrayOf(2, 1, 1, 1, 1, 1), MekanismEnergyCubeSides.read(emptyMap(), false))
        assertContentEquals(IntArray(6) { 2 }, MekanismEnergyCubeSides.read(emptyMap(), true))
        assertContentEquals(IntArray(6), MekanismEnergyCubeSides.read(nbt(IntArray(6)), true))
    }

    @Test
    fun `saved energy config uses exact relative side order and source modular data types`() {
        assertContentEquals(intArrayOf(0, 1, 2, 2, 2, 2), MekanismEnergyCubeSides.read(nbt(intArrayOf(0, 1, 4, 5, 6, 7)), false))
        assertContentEquals(intArrayOf(1, 1, 0, 2, 1, 2), MekanismEnergyCubeSides.read(nbt(intArrayOf(8, 9, 10, 14, -1, -3)), false))
        assertContentEquals(intArrayOf(2, 1, 1, 1, 1, 1), MekanismEnergyCubeSides.read(nbt(null), false))
    }

    @Test
    fun `malformed side data cannot select arbitrary geometry`() {
        for (value in listOf(intArrayOf(1), IntArray(7), listOf(0, 1, 2, 3, 4, 5), ByteArray(6), "0")) {
            assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeSides.read(nbt(value), false) }
        }
        assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeSides.read(mapOf("neoforge:attachments" to "bad"), false) }
        assertFailsWith<IllegalArgumentException> { MekanismEnergyCubeSides.read(mapOf("neoforge:attachments" to mapOf("mekanism:side_config" to "bad")), false) }
    }

    private fun nbt(value: Any?): Map<String, Any> = mapOf("neoforge:attachments" to mapOf("mekanism:side_config" to if (value == null) emptyMap() else mapOf("config0" to value)))
}
