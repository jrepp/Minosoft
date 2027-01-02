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

package de.bixilon.minosoft.protocol.packets.s2c.play.entity.spawn

import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.entities.entities.animal.Wolf
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["packet"])
class EntityObjectSpawnS2CPTest {

    fun `mob keeps the direction of its head`() {
        val session = createSession()
        val buffer = PlayOutByteBuffer(session).apply {
            writeVarInt(1)
            writeUUID(UUID(1L, 2L))
            writeVarInt(session.registries.entityType.getId(session.registries.entityType[Wolf.identifier]!!))
            repeat(3) { writeDouble(1.0) }
            writeByte(0) // pitch
            writeByte(64) // yaw
            writeByte(64) // head
            writeVarInt(0)
            repeat(3) { writeShort(0) }
        }

        val entity = EntityObjectSpawnS2CP(PlayInByteBuffer(buffer.toArray(), session)).entity

        assertTrue(entity is Wolf)
        assertEquals(entity.physics.rotation, EntityRotation(90.0f, 0.0f))
        assertEquals(entity.physics.headYaw, 90.0f)
        repeat(30) { entity.forceTick() }
        assertEquals(entity.renderInfo.also { it.draw(entity.lastTickTime) }.bodyYaw, 90.0f) // and the body does not turn away
    }
}
