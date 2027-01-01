/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.protocol.packets

import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.particle.data.ColorParticleData
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.protocol.packets.c2s.PlayC2SPacket
import de.bixilon.minosoft.protocol.packets.c2s.common.CookieResponseC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.block.GenerateStructureC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.chat.CommandSuggestionsC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.recipe.CraftingRecipeC2SP
import de.bixilon.minosoft.protocol.packets.s2c.common.CookieRequestS2CP
import de.bixilon.minosoft.protocol.packets.s2c.common.CustomReportDetailsS2CP
import de.bixilon.minosoft.protocol.packets.s2c.common.StoreCookieS2CP
import de.bixilon.minosoft.protocol.packets.s2c.play.block.BlockDataS2CP
import de.bixilon.minosoft.protocol.packets.s2c.play.chat.CommandSuggestionsS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.test.ITUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test

/** Packets that went wrong against a real 1.21.1 server, or that a vanilla server does not send by itself. */
@Test(groups = ["packet"], dependsOnGroups = ["version"])
class Packets1211IT {
    private lateinit var session: PlaySession

    @BeforeClass
    fun setup() {
        ITUtil.skipWithoutData("1.21.1")
        session = SessionTestUtil.createSession(version = "1.21.1")
    }

    private fun write(write: PlayOutByteBuffer.() -> Unit) = PlayOutByteBuffer(session).apply(write).toArray()
    private fun write(packet: PlayC2SPacket) = write { packet.write(this) }

    private fun <T> read(data: ByteArray, read: (PlayInByteBuffer) -> T): T {
        val buffer = PlayInByteBuffer(data, session)
        return read(buffer).also { assertEquals(buffer.offset, buffer.size) }
    }

    fun `particle with color`() {
        val type = session.registries.particleType[minecraft("entity_effect")]!!
        val data = write { writeVarInt(session.registries.particleType.getId(type)); writeInt(0xBF_FF_7F_3F.toInt()) }
        val particle = read(data) { it.readParticleData() } as ColorParticleData
        assertEquals(particle.color.rgba, 0xFF7F3FBF.toInt())
    }

    fun `block entity without a class`() {
        val data = write { writeBlockPosition(BlockPosition(1, 2, 3)); writeVarInt(20); writeNBT(mapOf("name" to "test")) } // structure block
        val packet = read(data, ::BlockDataS2CP)
        assertNull(packet.type)
        assertEquals(packet.nbt, mapOf("name" to "test"))
    }

    fun cookies() {
        val key = minecraft("test")
        val stored = read(write { writeResourceLocation(key); writeByteArray(byteArrayOf(1, 2)) }, ::StoreCookieS2CP)
        assertEquals(stored.key, key)
        assertEquals(stored.data, byteArrayOf(1, 2))
        stored.handle(session)

        val request = read(write { writeResourceLocation(key) }, ::CookieRequestS2CP)
        assertEquals(request.key, key)
        assertEquals(session.cookies[key], byteArrayOf(1, 2))

        assertEquals(write(CookieResponseC2SP(key, byteArrayOf(1, 2))), write { writeResourceLocation(key); writeBoolean(true); writeByteArray(byteArrayOf(1, 2)) })
        assertEquals(write(CookieResponseC2SP(key, null)), write { writeResourceLocation(key); writeBoolean(false) })
    }

    fun `report details`() {
        val packet = read(write { writeVarInt(1); writeString("a"); writeString("b") }, ::CustomReportDetailsS2CP)
        assertEquals(packet.details, mapOf("a" to "b"))
    }

    fun `command suggestions`() {
        assertEquals(write(CommandSuggestionsC2SP("/gam", true, transactionId = 3)), write { writeVarInt(3); writeString("/gam") })
        val packet = read(write { writeVarInt(3); writeVarInt(1); writeVarInt(4); writeVarInt(2); writeString("gamemode"); writeBoolean(false); writeString("gamerule"); writeBoolean(true); writeNBT("tip") }, ::CommandSuggestionsS2CP)
        assertEquals(packet.transactionId, 3)
        assertEquals(packet.start, 1)
        assertEquals(packet.length, 4)
        assertEquals(packet.matches, arrayOf("gamemode", "gamerule"))
    }

    fun `place a recipe by name`() {
        val recipe = object : Recipe {
            override val category = null
        }
        session.registries.recipes.add(null, minecraft("test"), recipe)
        assertEquals(write(CraftingRecipeC2SP(2, recipe, true)), write { writeByte(2); writeResourceLocation(minecraft("test")); writeBoolean(true) })
    }

    fun `generate a structure`() {
        val position = BlockPosition(1, 2, 3)
        assertEquals(write(GenerateStructureC2SP(position, 7, true)), write { writeBlockPosition(position); writeVarInt(7); writeBoolean(true) })
    }
}
