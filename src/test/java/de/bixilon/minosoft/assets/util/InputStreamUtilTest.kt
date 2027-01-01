/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.util

import de.bixilon.minosoft.assets.util.InputStreamUtil.readJsonObject
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class InputStreamUtilTest {

    @Test
    fun `trailing comma`() { // font/include/unifont.json in 1.21.1
        val json = """{"__ranges": ["Hangul Syllables",], "from": "a",}"""

        assertEquals(mapOf<String, Any>("__ranges" to listOf("Hangul Syllables"), "from" to "a"), json.byteInputStream().readJsonObject())
    }
}
