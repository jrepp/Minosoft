/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.fabric

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JeiLayoutTest {
    @Test
    fun wrappedTitlesAndOutputsStayClearOfInputs() {
        for (width in listOf(108f, 160f, 240f, 320f)) {
            for (height in listOf(10f, 24f, 36f)) {
                val cells = recipeIconPositions(width, height, 14, true)
                assertEquals(15, cells.size)
                assertTrue(cells.all { it.y >= height + 4f && it.x >= 0 && it.x + 18f <= width })
                cells.forEachIndexed { index, a ->
                    assertTrue(cells.drop(index + 1).all { b ->
                        kotlin.math.abs(a.x - b.x) >= 18f || kotlin.math.abs(a.y - b.y) >= 18f
                    })
                }
            }
        }
    }
}
