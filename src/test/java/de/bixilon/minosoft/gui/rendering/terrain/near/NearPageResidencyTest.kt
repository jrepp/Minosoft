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
import de.bixilon.minosoft.terrain.runtime.storage.TerrainSelectionPublication
import de.bixilon.minosoft.terrain.runtime.storage.TerrainViewKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NearPageResidencyTest {
    @Test
    fun `worker eviction is deferred and does not release a replacement in the same shard`() {
        val owners = NearPageResidency<Any>()
        val page = TerrainPageKey(TerrainDomain.NEAR, 0, -14, 4, 12, 1)
        val region = Any()
        val old = Any()
        val replacement = Any()
        owners.publish(page, region, old)
        kotlin.concurrent.thread { owners.retire(page, old) }.join()
        assertEquals(listOf(page), owners.group(sequenceOf(page))[region])
        owners.publish(page, region, replacement)
        owners.drain { _, _ -> error("released replacement") }
        owners.retire(page, replacement)
        owners.retire(page, replacement)
        var released = 0
        owners.drain { _, _ -> released++ }
        assertEquals(1, released)
        assertTrue(owners.group(sequenceOf(page)).isEmpty())
    }

    @Test
    fun `stale visible list after eviction promotes only drawable pages and recovers on republication`() {
        val owners = NearPageResidency<Any>()
        val view = TerrainViewKey("minosoft:main")
        val publication = TerrainSelectionPublication()
        val floor = TerrainPageKey(TerrainDomain.NEAR, 0, -2, 3, 0, 1)
        val roof = floor.copy(y = 4)
        val incoming = floor.copy(x = -1)
        val region = Any()
        owners.publish(floor, region)
        owners.publish(roof, region)
        val visible = listOf(floor, roof)
        assertEquals(visible.toSet(), owners.select(publication, view, visible))
        owners.remove(floor)
        owners.publish(incoming, region)
        val requested = visible + incoming
        val active = owners.select(publication, view, requested)
        assertEquals(mapOf(region to listOf(roof, incoming)), requested.filter(active::contains).groupBy(owners::get))
        owners.publish(floor, region)
        assertEquals(requested.toSet(), owners.select(publication, view, requested))
        requested.forEach(owners::remove)
        assertTrue(owners.select(publication, view, requested).isEmpty())
    }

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
