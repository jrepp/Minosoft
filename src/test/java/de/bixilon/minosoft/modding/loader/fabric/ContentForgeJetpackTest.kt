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

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.kmath.vec.vec2.f.Vec2f
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContentForgeJetpackTest {
    private fun payload(version: Int = 1, flags: Int = 1, ticks: Int = 60, capacity: Int = 2400) =
        ByteBuffer.allocate(10).put(version.toByte()).put(flags.toByte()).putInt(ticks).putInt(capacity).array()

    @Test
    fun `status reads the server's ten bytes`() {
        assertEquals(JetpackStatus(worn = true, hover = false, ticks = 60, capacity = 2400), JetpackStatus.decode(payload()))
        assertEquals(JetpackStatus(worn = true, hover = true, ticks = 0, capacity = 200), JetpackStatus.decode(payload(flags = 3, ticks = 0, capacity = 200)))
        assertEquals(JetpackStatus(worn = false, hover = false, ticks = 0, capacity = 1), JetpackStatus.decode(payload(flags = 0, ticks = 0, capacity = 1)))
    }

    @Test
    fun `status rejects what the server never sends`() {
        val broken = listOf(
            ByteArray(0), payload() + 0, payload(version = 2), payload(flags = 4), payload(flags = -1),
            payload(ticks = -1), payload(ticks = 2401), payload(ticks = 0, capacity = 0),
        )
        for (bytes in broken) assertFailsWith<IllegalArgumentException>(bytes.contentToString()) { JetpackStatus.decode(bytes) }
    }

    @Test
    fun `seconds keep one decimal`() {
        assertEquals("9.9 s", JetpackStatus(true, false, 199, 200).seconds)
        assertEquals("0.0 s", JetpackStatus(true, false, 1, 200).seconds)
    }

    @Test
    fun `view appears with the jetpack and redraws only on change`() {
        var status: JetpackStatus? = null
        val view = JetpackView({ status }) { null }
        assertFalse(view.update())
        assertEquals(Vec2f.EMPTY, view.size)

        status = JetpackStatus(worn = true, hover = false, ticks = 60, capacity = 2400)
        assertTrue(view.update())
        assertTrue(view.size.x > 0.0f)
        assertFalse(view.update())

        status = JetpackStatus(worn = false, hover = false, ticks = 0, capacity = 1)
        assertTrue(view.update())
        assertEquals(Vec2f.EMPTY, view.size)
    }
}
