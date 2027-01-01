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

package de.bixilon.minosoft.protocol.recorder

import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Sits between a client and a server, passes every byte on unchanged and records the packets. Listens on this computer only. */
class PacketRecorder(
    port: Int,
    private val server: InetSocketAddress,
    private val directory: Path,
    private val finished: (PacketRecording) -> Unit = {},
    private val names: (Int) -> PacketNames,
) : Closeable {
    private val listener = ServerSocket(port, 50, InetAddress.getLoopbackAddress())
    private val open: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val connections = AtomicInteger()
    val port: Int get() = listener.localPort

    fun run() {
        while (!listener.isClosed) {
            val client = try {
                listener.accept()
            } catch (error: IOException) {
                if (listener.isClosed) return
                throw error
            }
            val number = connections.incrementAndGet()
            thread(name = "recorder-$number") { connect(client, number) }
        }
    }

    private fun connect(client: Socket, number: Int) {
        open += client
        val target = Socket()
        open += target
        try {
            client.tcpNoDelay = true
            target.tcpNoDelay = true
            target.connect(server, CONNECT_TIMEOUT)
            val recording = PacketRecording(directory.resolve("connection-%03d".format(number)))
            recording.use {
                val tracker = PacketTracker(names)
                val replies = thread(name = "recorder-$number-s2c") { pass(true, target, client, tracker, recording) }
                pass(false, client, target, tracker, recording)
                replies.join()
            }
            // Consumers may read both files as soon as the callback runs.
            finished(recording)
        } catch (error: IOException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Connection $number: ${error.message}" }
        } finally {
            for (socket in listOf(client, target)) {
                socket.close()
                open -= socket
            }
        }
    }

    private fun pass(clientbound: Boolean, from: Socket, to: Socket, tracker: PacketTracker, recording: PacketRecording) {
        try {
            val input = from.getInputStream().buffered()
            val output = to.getOutputStream()
            var readable = true
            while (readable && !tracker.encrypted) {
                val length = readLength(input) ?: break
                val frame = input.readNBytes(length)
                if (frame.size < length) throw EOFException("Connection ended inside a packet.")
                // Before it is passed on: the answer may already use the new compression or state.
                try {
                    recording.add(tracker.read(clientbound, frame))
                } catch (error: RuntimeException) {
                    recording.note("${if (clientbound) "s2c" else "c2s"} is unreadable from here: ${error.message}")
                    readable = false
                }
                output.write(varInt(length) + frame)
            }
            if (tracker.encrypted) recording.note("${if (clientbound) "s2c" else "c2s"} is encrypted from here. Use a server with online-mode=false.")
            input.copyTo(output)
        } catch (_: IOException) {
            // either side left
        } finally {
            from.close()
            to.close()
        }
    }

    private fun readLength(input: InputStream): Int? {
        var value = 0
        for (shift in 0 until 21 step 7) {
            val byte = input.read()
            if (byte < 0) return null
            value = value or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return value
        }
        throw IOException("Packet length is longer than three bytes.")
    }

    override fun close() {
        listener.close()
        open.forEach(Socket::close)
    }

    private companion object {
        const val CONNECT_TIMEOUT = 5_000
    }
}
