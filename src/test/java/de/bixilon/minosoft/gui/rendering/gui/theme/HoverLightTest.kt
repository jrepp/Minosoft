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

package de.bixilon.minosoft.gui.rendering.gui.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class HoverLightTest {
    private val time = TestTimeSource()
    private val light = HoverLight(time)

    @Test
    fun `light fades in with one glint and then rests`() {
        assertFalse(light.advance())
        light.enter(10.0f)
        time += 60.milliseconds
        assertTrue(light.advance())
        assertEquals(0.5f, light.level, 0.01f)
        assertNotNull(light.glint)

        time += 500.milliseconds
        assertTrue(light.advance())
        assertEquals(1.0f, light.level)
        assertNull(light.glint)
        time += 500.milliseconds
        assertFalse(light.advance())
    }

    @Test
    fun `leaving early fades from where the light was`() {
        light.enter(0.0f)
        time += 60.milliseconds
        light.advance()
        light.leave()
        time += 110.milliseconds
        assertTrue(light.advance())
        assertEquals(0.25f, light.level, 0.01f)
        assertNull(light.glint)
        time += 1000.milliseconds
        light.advance()
        assertEquals(0.0f, light.level)
        assertFalse(light.advance())
    }

    @Test
    fun `moving within a control does not repeat the glint`() {
        light.enter(0.0f)
        time += 1000.milliseconds
        light.advance()
        light.enter(5.0f)
        light.move(9.0f)
        assertFalse(light.advance())
        assertEquals(9.0f, light.x)
    }
}
