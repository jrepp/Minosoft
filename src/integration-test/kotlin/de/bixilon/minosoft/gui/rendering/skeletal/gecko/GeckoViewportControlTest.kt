/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.testng.Assert.assertEquals
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

class GeckoViewportControlTest {
    @Test
    fun mapsCenteredCropWithoutChangingDepth() {
        val viewport = GeckoViewportControl(1708, 960)
        assertEquals(viewport.cropX, 726); assertEquals(viewport.cropY, 352)
        val matrix = MMat4f().apply { clearAssign(); this[0, 3] = .25f; this[1, 3] = -.5f; this[2, 3] = .75f }
        viewport.remap(matrix)
        assertEquals(matrix[0, 3].toDouble(), (.25 * 256 / 1708), 1e-7)
        assertEquals(matrix[1, 3].toDouble(), (-.5 * 256 / 960), 1e-7)
        assertEquals(matrix[2, 3], .75f)
        expectThrows(IllegalArgumentException::class.java) { GeckoViewportControl(1707, 960) }
        expectThrows(IllegalArgumentException::class.java) { GeckoViewportControl(100, 960) }
    }
}
