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

package de.bixilon.minosoft.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.data.colors.DyeColors
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.entities.data.EntityData
import de.bixilon.minosoft.data.entities.entities.TamableAnimal
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities"])
class WolfTest {

    private fun create(version: String? = null): Wolf {
        val session = createSession(version = version)
        return Wolf(session, session.registries.entityType[Wolf.identifier]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY).apply { startInit() }
    }

    fun `collar color`() {
        val wolf = create()
        assertEquals(wolf.collarColor, DyeColors.RED) // not sent if it is the default
        for ((id, color) in mapOf(0 to DyeColors.WHITE, 11 to DyeColors.BLUE, 14 to DyeColors.RED, 15 to DyeColors.BLACK, 16 to DyeColors.RED)) {
            wolf.data[Wolf.COLLAR_COLOR_DATA] = id
            assertEquals(wolf.collarColor, color, "$id")
        }
    }

    fun `collar color before the flattening`() {
        val wolf = create(IT.VERSION_LEGACY.name)
        assertEquals(wolf.collarColor, DyeColors.RED)
        for ((id, color) in mapOf(15 to DyeColors.WHITE, 4 to DyeColors.BLUE, 1 to DyeColors.RED, 0 to DyeColors.BLACK)) {
            wolf.data[Wolf.COLLAR_COLOR_DATA] = id
            assertEquals(wolf.collarColor, color, "$id")
        }
    }

    fun `angry with time left`() {
        val wolf = create()
        assertFalse(wolf.isAngry)
        wolf.data[Wolf.ANGER_TIME_DATA] = 20
        assertTrue(wolf.isAngry)
        wolf.data[Wolf.ANGER_TIME_DATA] = 0
        assertFalse(wolf.isAngry)
    }

    fun `angry before the anger time`() {
        val wolf = create(IT.VERSION_LEGACY.name)
        wolf.data[TamableAnimal.FLAGS_DATA] = 0x01
        assertFalse(wolf.isAngry)
        wolf.data[TamableAnimal.FLAGS_DATA] = 0x02
        assertTrue(wolf.isAngry)
    }
}
