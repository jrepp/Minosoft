/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.*

class MekanismPlacementTest {
    @Test
    fun `source cardinal boundaries wrap yaw and preserve asymmetric pitch rounding`() {
        val cases = listOf(0f to "north",44.99f to "north",45f to "east",134.99f to "east",135f to "south",225f to "west",315f to "north",
            -45f to "north",-45.01f to "west",-135f to "west",-225f to "south",-315f to "east",405f to "east")
        for ((yaw,expected) in cases) for (turns in -2..2) {
            assertEquals(MekanismPlacement.facing(yaw+turns*360f,0f,true),expected)
            assertEquals(MekanismPlacement.facing(yaw+turns*360f,89f,false),expected)
        }
        for ((pitch,expected) in listOf(64.49f to "east",64.5f to "up",-64.5f to "east",-64.51f to "down",90f to "up",-90f to "down")) {
            assertEquals(MekanismPlacement.facing(90f,pitch,true),expected)
        }
        for (invalid in listOf(Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { MekanismPlacement.facing(invalid,0f,true) }
            assertFailsWith<IllegalArgumentException> { MekanismPlacement.facing(0f,invalid,true) }
        }
    }
}
