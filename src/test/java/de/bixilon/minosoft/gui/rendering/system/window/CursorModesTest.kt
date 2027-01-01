/*
 * Minosoft
 * Copyright (C) 2021 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.system.window

import kotlin.test.Test
import kotlin.test.assertEquals

class CursorModesTest {
    @Test
    fun `gameplay captures on startup and after closing a menu`() {
        val modes = listOf(false, true, false).map { CursorModes.forInput(cursorCatch = true, hasHandler = it) }
        assertEquals(listOf(CursorModes.DISABLED, CursorModes.NORMAL, CursorModes.DISABLED), modes)
    }

    @Test
    fun `cursor opt out leaves gameplay and menus free`() {
        for (hasHandler in listOf(false, true)) {
            assertEquals(CursorModes.NORMAL, CursorModes.forInput(cursorCatch = false, hasHandler = hasHandler))
        }
    }
}
