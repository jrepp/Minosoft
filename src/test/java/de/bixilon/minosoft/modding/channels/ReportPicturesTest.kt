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

package de.bixilon.minosoft.modding.channels

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import java.util.Random
import javax.imageio.ImageIO

class ReportPicturesTest {
    private fun noise() = BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB).apply {
        val random = Random(1)
        for (y in 0 until height) for (x in 0 until width) setRGB(x, y, random.nextInt(0x1000000))
    }

    @Test
    fun `a message has the length, the client and the picture`() {
        val message = ByteBuffer.wrap(ReportPictures.message(byteArrayOf(1, 2), byteArrayOf(3, 4, 5)))
        assertEquals(2, message.getInt())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), ByteArray(5).also(message::get))
    }

    @Test
    fun `parts fit and lose nothing`() {
        for ((size, count) in mapOf(1 to 1, ReportPictures.PART to 1, ReportPictures.PART + 1 to 2, 100_000 to 4)) {
            val message = ByteArray(size) { it.toByte() }
            val parts = ReportPictures.parts(message)
            assertEquals(count, parts.size)
            assertTrue(parts.all { it.size <= ReportPictures.PART })
            assertArrayEquals(message, parts.reduce(ByteArray::plus))
        }
    }

    @Test
    fun `every pixel is kept while it fits`() {
        val image = noise()
        val read = ImageIO.read(ReportPictures.encode(image, Int.MAX_VALUE).inputStream())
        for (y in 0 until image.height) for (x in 0 until image.width) assertEquals(image.getRGB(x, y), read.getRGB(x, y))
    }

    @Test
    fun `a large picture becomes a JPEG, a larger one fails`() {
        val bytes = ReportPictures.encode(noise(), 50_000)
        assertTrue(bytes.size <= 50_000 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte())
        assertThrows(IllegalStateException::class.java) { ReportPictures.encode(noise(), 1000) }
    }

    @Test
    fun `reads the channels of a server`() {
        assertEquals(listOf("a:b", "forge_bridge:picture"), ReportPictures.advertised("a:b\u0000forge_bridge:picture".toByteArray()))
    }
}
