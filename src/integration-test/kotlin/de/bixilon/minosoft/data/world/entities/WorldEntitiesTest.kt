/*
 * Minosoft
 * Copyright (C) 2020-2024 Moritz Zwerger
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

package de.bixilon.minosoft.data.world.entities

import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.observer.set.SetObserver.Companion.observeSet
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.entities.entities.Entity
import de.bixilon.minosoft.data.entities.entities.animal.Pig
import de.bixilon.minosoft.data.entities.entities.player.local.LocalPlayerEntity
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit


@Test(groups = ["world"])
class WorldEntitiesTest {

    private fun create() = WorldEntities()
    private fun entity(): Entity {
        return Pig::class.java.allocate()
    }

    private fun player(): Entity {
        return LocalPlayerEntity::class.java.allocate()
    }

    fun `world initialization retains login identity instead of the local account fallback`() {
        de.bixilon.minosoft.test.IT.VERSION
        val session = de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession(version = "1.20.4")
        val accepted = UUID.fromString("77968ab3-520b-3c2a-9755-edd1f016c269")
        assertNotEquals(accepted, session.account.uuid)
        session.world.entities.add(null, accepted, session.player)
        // Match login: do not query/cache the local UUID before initializing the world.
        session.world.entities.initializeLocal(session, 27)
        assertEquals(session.player.uuid, accepted)
        assertSame(session.world.entities[accepted], session.player)
        assertSame(session.world.entities[27], session.player)
        session.world.entities.initializeLocal(session, 28)
        assertEquals(session.player.uuid, accepted)
        assertSame(session.world.entities[accepted], session.player)
        assertNull(session.world.entities[27])
    }

    fun setup() {
        create()
    }

    fun `properly observe`() {
        val entities = create()
        var notified = 0
        entities::entities.observeSet(this) { notified++ }
        val entity = entity()
        entities.add(12, UUID(0L, 0L), entity)
        assertEquals(notified, 1)
    }

    fun `id adding and removing`() {
        val entities = create()
        val entity = entity()
        entities.add(12, null, entity)
        assertEquals(entities.getId(entity), 12)
        entities.remove(entity)
        assertEquals(entities.getId(entity), null)
    }

    fun `uuid adding and removing`() {
        val entities = create()
        val entity = entity()
        entities.add(null, UUID(1, 1), entity)
        assertEquals(entities.getUUID(entity), UUID(1, 1))
        entities.remove(entity)
        assertEquals(entities.getUUID(entity), null)
    }

    fun `tick snapshot releases entity index lock before asynchronous join`() {
        val entities = create()
        val first = entity()
        val second = entity()
        entities.add(1, UUID(1, 1), first)
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "world-entities-tick-lock-test").apply { isDaemon = true }
        }
        val tickSnapshot = WorldEntities::class.java.declaredMethods.single {
            it.name.startsWith("tickSnapshot")
        }.apply { isAccessible = true }
        try {
            CompletableFuture.runAsync({
                tickSnapshot.invoke(entities, { snapshot: List<Entity> ->
                    assertEquals(snapshot.size, 1)
                    assertSame(snapshot.single(), first)
                    entities.add(2, UUID(2, 2), second)
                    assertEquals(entities.getUUID(first), UUID(1, 1))
                })
            }, executor).get(1, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }
        assertEquals(entities.entities, setOf(first, second))
    }

    fun `forbid removing local player`() {
        val entities = create()
        val player = player()
        entities.add(2, UUID(1, 2), player)
        entities.remove(player)
        assertNull(entities.getId(player))
        assertNull(entities.getUUID(player))
        assertTrue(player in entities.entities)
    }

    fun `clear with local player`() {
        val entities = create()
        val entity = entity()
        val player = player()

        entities::entities.observeSet(this) { if (player in it.removes) Broken() }
        entities.add(1, UUID(1, 1), entity)
        entities.add(2, UUID(1, 2), player)
        entities.clear(PlaySession::class.java.allocate().apply { this::player.forceSet(player) }, true)

        assertNull(entities.getId(player))
        assertNull(entities.getId(entity))
        assertNull(entities.getUUID(player))
        assertNull(entities.getUUID(entity))
        assertTrue(player in entities.entities)
        assertFalse(entity in entities.entities)
    }

    fun `clear but not local player`() {
        val entities = create()
        val entity = entity()
        val player = player()

        entities::entities.observeSet(this) { if (player in it.removes) Broken() }
        entities.add(1, UUID(1, 1), entity)
        entities.add(2, UUID(1, 2), player)
        entities.clear(PlaySession::class.java.allocate().apply { this::player.forceSet(player) }, false)

        assertEquals(entities.getId(player), 2)
        assertNull(entities.getId(entity))
        assertEquals(entities.getUUID(player), UUID(1, 2))
        assertNull(entities.getUUID(entity))
        assertTrue(player in entities.entities)
        assertFalse(entity in entities.entities)
    }
}
