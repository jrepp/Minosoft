/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.entities.entities.player.Hands
import kotlin.test.*

class MekanismItemModesTest {
    @Test fun `default and exact IntTag mode codec preserve upstream modulo semantics`() {
        assertEquals(0,MekanismItemModes.CONFIGURATOR.read(emptyMap()))
        for (mode in listOf(-1,0,6,10,11,Int.MIN_VALUE,Int.MAX_VALUE)) {
            assertEquals(Math.floorMod(mode,11),MekanismItemModes.CONFIGURATOR.read(mapOf("neoforge:attachments" to mapOf("mekanism:configurator_mode" to mode))))
        }
        for (bad in listOf("energy",6L,6.toByte(),1.5)) {
            assertFailsWith<IllegalArgumentException> { MekanismItemModes.CONFIGURATOR.read(mapOf("neoforge:attachments" to mapOf("mekanism:configurator_mode" to bad))) }
        }
        assertFailsWith<IllegalArgumentException> { MekanismItemModes.CONFIGURATOR.read(mapOf("neoforge:attachments" to List(1) { 0 })) }
    }
    @Test fun `all root radial requests have exact hand path and source ordinal`() {
        assertEquals(11,MekanismItemModes.CONFIGURATOR.modes.size)
        for (hand in Hands.VALUES) for (mode in 0..10) {
            assertContentEquals(byteArrayOf(if (hand==Hands.MAIN) 0 else 1,0,mode.toByte()),MekanismItemModes.CONFIGURATOR.encode(hand,0,mode))
        }
        for (mode in listOf(-1,11,Int.MAX_VALUE)) assertFailsWith<IllegalArgumentException> { MekanismItemModes.CONFIGURATOR.encode(Hands.MAIN,0,mode) }
    }
}
