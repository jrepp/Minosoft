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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import de.bixilon.minosoft.properties.MinosoftProperties
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.play.PlayChannelHandler
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.util.json.Jackson
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.atan

/**
 * Gives a server the view of the world when the player reports a problem there. The interface and the chat are never in it.
 * The server's side is the Forge Bridge of Content Forge, which describes the messages in docs/game-contract.md.
 */
object ReportPictures {
    val CHANNEL = ResourceLocation.of("forge_bridge:picture")
    private const val CONTRACT = 1
    internal const val PART = 30_000
    private const val MOST = 8 shl 20
    private const val PIXELS = 16L shl 20
    private const val PAUSE = 1_000_000_000L
    private const val QUALITY = 0.92f

    fun register(session: PlaySession) {
        val channels = session.channels.play
        channels[DefaultPluginChannels.REGISTER] = object : PlayChannelHandler {
            override fun handle(buffer: PlayInByteBuffer) {
                // Only servers that have the channel learn of it
                if (!session.profiles.session.reportPictures || CHANNEL.toString() !in advertised(buffer.readByteArray(buffer.size))) return
                channels.sendRaw(DefaultPluginChannels.REGISTER, CHANNEL.toString().toByteArray(Charsets.US_ASCII))
            }
        }
        channels[CHANNEL] = Handler(session)
    }

    internal fun advertised(payload: ByteArray): List<String> = payload.toString(Charsets.US_ASCII).split('\u0000')

    private class Handler(private val session: PlaySession) : PlayChannelHandler {
        private var last = System.nanoTime() - PAUSE

        override fun handle(buffer: PlayInByteBuffer) {
            if (buffer.readVarInt() != CONTRACT) return
            val id = buffer.readUUID()
            val most = buffer.readVarInt().coerceAtMost(MOST)
            val now = System.nanoTime()
            if (!session.profiles.session.reportPictures || most <= 0 || now - last < PAUSE) return
            last = now
            val context = session.rendering?.context?.takeIf { it.state.active } ?: return
            context.framebuffer.onView { take(context, id, most) }
        }

        private fun take(context: RenderContext, id: UUID, most: Int) {
            val size = context.window.size
            if (size.x < 1 || size.y < 1 || size.x.toLong() * size.y > PIXELS) return
            val client = client(context, size)
            val pixels = context.system.readPixels(Vec2i.EMPTY, size)
            DefaultIOPool += {
                try {
                    send(id, message(client, encode(image(pixels), most)))
                } catch (error: Throwable) {
                    Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Could not send a picture with the report: $error" }
                }
            }
        }

        private fun send(id: UUID, message: ByteArray) {
            val parts = parts(message)
            for ((index, part) in parts.withIndex()) {
                val out = PlayOutByteBuffer(session)
                out.writeUUID(id)
                out.writeVarInt(index)
                out.writeVarInt(parts.size)
                out.writeBareByteArray(part)
                session.channels.play.sendRaw(CHANNEL, out.toArray())
            }
            session.util.sendInternal("§7The report has a picture of what you saw, without the interface.")
        }
    }

    private fun client(context: RenderContext, size: Vec2i): ByteArray {
        val view = context.camera.view.view
        val eye = view.eyePosition
        return Jackson.MAPPER.writeValueAsBytes(mapOf(
            "name" to "Minosoft", "version" to MinosoftProperties.general.name.take(64), "width" to size.x, "height" to size.y,
            "fov" to Math.toDegrees(2.0 * atan(1.0 / context.camera.matrix.projectionMatrix[1, 1])),
            "eye" to listOf(eye.x, eye.y, eye.z), "yaw" to view.rotation.yaw, "pitch" to view.rotation.pitch,
        ))
    }

    internal fun message(client: ByteArray, picture: ByteArray): ByteArray =
        java.nio.ByteBuffer.allocate(Int.SIZE_BYTES + client.size + picture.size).putInt(client.size).put(client).put(picture).array()

    internal fun parts(message: ByteArray): List<ByteArray> =
        (message.indices step PART).map { message.copyOfRange(it, minOf(it + PART, message.size)) }

    /** The window's rows start at the bottom, those of a picture at the top. */
    internal fun image(pixels: TextureBuffer): BufferedImage {
        val image = BufferedImage(pixels.size.x, pixels.size.y, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until pixels.size.y) for (x in 0 until pixels.size.x) image.setRGB(x, pixels.size.y - 1 - y, pixels.getRGBA(x, y).argb)
        return image
    }

    /** A PNG, as it shows every pixel, or a JPEG if that is too large. */
    internal fun encode(image: BufferedImage, most: Int): ByteArray {
        val out = ByteArrayOutputStream()
        check(ImageIO.write(image, "png", out)) { "PNG encoder is unavailable" }
        if (out.size() <= most) return out.toByteArray()
        out.reset()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        try {
            ImageIO.createImageOutputStream(out).use {
                writer.output = it
                val options = writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = QUALITY }
                writer.write(null, IIOImage(image, null, null), options)
            }
        } finally {
            writer.dispose()
        }
        check(out.size() <= most) { "The picture is too large" }
        return out.toByteArray()
    }
}
