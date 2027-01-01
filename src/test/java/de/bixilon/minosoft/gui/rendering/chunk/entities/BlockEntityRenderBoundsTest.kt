/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk.entities

import de.bixilon.minosoft.data.world.positions.BlockPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BlockEntityRenderBoundsTest {
    @Test fun `render extent is finite bounded ordered and offset without losing negative coordinates`() {
        for (bad in listOf(Double.NaN,Double.POSITIVE_INFINITY,-257.0)) {
            assertFailsWith<IllegalArgumentException> { BlockEntityRenderBounds(bad,0.0,0.0,1.0,1.0,1.0) }
        }
        assertFailsWith<IllegalArgumentException> { BlockEntityRenderBounds(1.0,0.0,0.0,1.0,1.0,1.0) }
        val world = BlockEntityRenderBounds(-2.0,0.0,-2.0,3.0,7.0,3.0).world(BlockPosition(-20,110,-30))
        assertEquals(-22.0,world.min.x); assertEquals(117.0,world.max.y); assertEquals(-27.0,world.max.z)
    }
}
