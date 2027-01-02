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

package de.bixilon.minosoft.gui.rendering.system.opengl.buffer.uniform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UniformBufferRingTest {

    @Test
    fun `writes never overlap until it starts over`() {
        for (alignment in listOf(1, 16, 256)) {
            val ring = UniformBufferRing(capacity = 16384, window = 4096, alignment = alignment)
            var end = 4096 // initial upload
            var restarts = 0
            for (i in 0 until 200) {
                val bytes = 64 * (1 + i * 7 % 64)
                if (ring.next(bytes)) {
                    restarts++
                    assertEquals(0, ring.offset)
                } else {
                    assertTrue(ring.offset >= end)
                }
                assertEquals(0, ring.offset % alignment)
                assertTrue(ring.offset + 4096 <= 16384)
                end = ring.offset + bytes
            }
            assertTrue(restarts > 10)
        }
    }

    @Test
    fun `small writes are packed`() {
        val ring = UniformBufferRing(capacity = 16384, window = 4096, alignment = 256)
        val offsets = List(3) { ring.next(300); ring.offset }
        assertEquals(listOf(4096, 4608, 5120), offsets)
    }

    @Test
    fun `a buffer with room for one always starts over`() {
        val ring = UniformBufferRing(capacity = 4096, window = 4096, alignment = 256)
        for (i in 0..2) assertTrue(ring.next(64))
    }

    @Test
    fun `invalid sizes`() {
        assertFailsWith<IllegalArgumentException> { UniformBufferRing(100, 200, 16) }
        assertFailsWith<IllegalArgumentException> { UniformBufferRing(100, 50, 0) }
        assertFailsWith<IllegalArgumentException> { UniformBufferRing(100, 50, 16).next(51) }
        assertFailsWith<IllegalArgumentException> { UniformBufferRing(100, 50, 16).next(0) }
    }
}
