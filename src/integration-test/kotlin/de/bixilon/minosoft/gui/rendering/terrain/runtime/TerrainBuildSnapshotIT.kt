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

package de.bixilon.minosoft.gui.rendering.terrain.runtime

import de.bixilon.minosoft.data.world.chunk.LightTestingUtil
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds

@Test(groups = ["chunk"])
class TerrainBuildSnapshotIT {

    /** Light updates lock a neighbour while holding their own chunk, capturing in between must not block them. */
    fun `capture does not hold chunks while waiting for another one`() {
        val center = LightTestingUtil.createChunkWithNeighbours()
        val section = center.sections.create(0, light = false)!!
        val chunks = (listOf(center) + center.neighbours.array.filterNotNull()).sortedWith(compareBy({ it.position.x }, { it.position.z }))
        val snapshot = CompletableFuture<TerrainBuildSnapshot>()

        chunks.last().lock.lock()
        try {
            val capture = thread(isDaemon = true) { snapshot.complete(TerrainBuildSnapshot.capture(section)) }
            val timeout = System.nanoTime() + 5.seconds.inWholeNanoseconds
            while (capture.state != Thread.State.WAITING && System.nanoTime() < timeout) Thread.onSpinWait()

            for (chunk in chunks) {
                assertTrue(chunk.lock.lock(1.seconds), "Chunk ${chunk.position} is held while waiting!")
                chunk.lock.unlock()
            }
        } finally {
            chunks.last().lock.unlock()
        }

        assertNotNull(snapshot.get(5, TimeUnit.SECONDS))
        assertTrue(chunks.none { it.lock.isLocked })
    }
}
