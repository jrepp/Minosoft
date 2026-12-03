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

package de.bixilon.minosoft.gui.rendering.terrain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class TerrainLoadingDrawTest {
    @Test
    fun `translucent run splitting preserves draw order and never loses a page`() {
        val pages = listOf(1, 2, 3, 4, 5)
        val steps = listOf(16, 16, 2, 2, 16)
        val actual = mutableListOf<Pair<List<Int>, Int>>()
        TerrainLoadingDraw.runs(pages, { steps[it - 1] }) { run, step -> actual += run to step }
        assertEquals(listOf(listOf(1, 2) to 16, listOf(3, 4) to 2, listOf(5) to 16), actual)
        assertEquals(pages, actual.flatMap { it.first })
        TerrainLoadingDraw.runs(pages, { 16 }) { run, _ -> assertSame(pages, run) }
    }
}
