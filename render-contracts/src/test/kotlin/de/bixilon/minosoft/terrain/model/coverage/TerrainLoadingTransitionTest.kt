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

package de.bixilon.minosoft.terrain.model.coverage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TerrainLoadingTransitionTest {
    @Test
    fun `reveal is bounded monotonic and completes without changing established terrain`() {
        assertEquals(16, TerrainLoadingTransition.step(-1, 0))
        assertEquals(0, TerrainLoadingTransition.step(100, 99))
        val steps = (100L..124L).map { TerrainLoadingTransition.step(100, it) }
        assertEquals(0, steps.first())
        assertEquals(16, steps.last())
        assertTrue(steps.zipWithNext().all { (a, b) -> a <= b })
        assertTrue(steps.any { it in 1..15 })
        assertEquals(16, TerrainLoadingTransition.step(100, Long.MAX_VALUE))
    }
}
