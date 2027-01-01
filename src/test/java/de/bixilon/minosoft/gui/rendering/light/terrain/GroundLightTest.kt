/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.gui.rendering.light.terrain

import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.data.world.positions.BlockPosition
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class GroundLightTest {
    private val day = LightLevel(0, 15).index
    private val face = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f)

    private fun sample(enabled: Boolean, solid: Boolean, floor: Int = 0): TerrainQuadLight {
        val lighting = SmoothTerrainLighting(
            lightAt = { if (it.y < 0) floor else day },
            opaqueAt = { solid && it.y < 0 },
            groundLight = enabled,
        )
        return lighting.calculate(BlockPosition(0, 0, 0), Directions.NORTH, face, day, true)
    }

    @Test
    fun solidFloorPreservesSkyAndKeepsContactOcclusion() {
        val original = sample(false, true)
        val fixed = sample(true, true)
        assertEquals(8, LightLevel(original.light[0].toByte()).sky)
        assertContentEquals(IntArray(4) { day }, fixed.light)
        assertContentEquals(original.brightness, fixed.brightness)
    }

    @Test
    fun openDarkSpaceAndLightSourcesAreUnchanged() {
        assertContentEquals(sample(false, false).light, sample(true, false).light)
        assertContentEquals(sample(false, true, 15).light, sample(true, true, 15).light)
    }
}
