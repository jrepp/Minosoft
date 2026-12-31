/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.baked

import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GroundBounceTest {
    private val bark = RGBColor(150, 150, 150)
    private val moss = RGBColor(98, 140, 57)

    @Test
    fun gradientStopsAtFirstBlockAndPreservesNeutralGround() {
        val foot = GroundBounce.apply(bark, moss, 0f)
        val mid = GroundBounce.apply(bark, moss, 0.5f)
        assertTrue(foot.green > mid.green && mid.green > bark.green)
        assertTrue(foot.blue < mid.blue && mid.blue < bark.blue)
        assertEquals(bark, GroundBounce.apply(bark, moss, 1f))
        assertEquals(bark, GroundBounce.apply(bark, RGBColor(130,130,130), 0f))
        assertEquals(bark, GroundBounce.apply(bark, RGBColor(0), 0f))
    }

    @Test
    fun castCannotWrapOrMakeBlackGlow() {
        assertEquals(255, GroundBounce.apply(RGBColor(0xffffff), moss, 0f).green)
        assertEquals(0, GroundBounce.apply(RGBColor(0), moss, 0f).rgb)
        assertEquals(GroundBounce.apply(bark,moss,0f), GroundBounce.apply(bark,moss,-1f))
    }
}
