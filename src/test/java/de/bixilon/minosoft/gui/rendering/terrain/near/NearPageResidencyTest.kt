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

package de.bixilon.minosoft.gui.rendering.terrain.near

import de.bixilon.minosoft.terrain.model.identity.TerrainDomain
import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NearPageResidencyTest {
    @Test
    fun `replacement across shards moves draw ownership and retires exactly one prior device`() {
        val owners = NearPageResidency<Any>()
        val floor = TerrainPageKey(TerrainDomain.NEAR, 0, -2, 3, 0, 1)
        val roof = floor.copy(y = 4)
        val first = Any()
        val second = Any()
        assertNull(owners.publish(floor, first))
        assertNull(owners.publish(roof, first))
        assertNull(owners.publish(floor, first))
        val version = owners.publications.getValue(floor)
        assertSame(first, owners.publish(floor, second))
        assertTrue(owners.publications.getValue(floor) > version)
        assertEquals(mapOf(second to listOf(floor), first to listOf(roof)), listOf(floor, roof).groupBy(owners::get))
        assertSame(second, owners.remove(floor))
        assertNull(owners.remove(floor))
        assertEquals(setOf(roof), owners.publications.keys)
        owners.clear()
        assertTrue(owners.publications.isEmpty())
        assertEquals(0L, owners.revision)
    }
}
