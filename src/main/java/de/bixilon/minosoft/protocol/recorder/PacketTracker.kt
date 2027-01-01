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

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

enum class RecordedState { HANDSHAKE, STATUS, LOGIN, CONFIGURATION, PLAY }

class RecordedPacket(val clientbound: Boolean, val state: RecordedState, val id: Int, val name: String?, val body: ByteArray)

/**
 * Follows one connection without changing it. Both directions change state on their own packets:
 * the server can already send configuration while the client still has to confirm the login.
 */
class PacketTracker(private val names: (Int) -> PacketNames) {
    private var table = PacketNames.NONE
    private var clientbound = RecordedState.HANDSHAKE
    private var serverbound = RecordedState.HANDSHAKE
    private var compressed = false
    private var hasConfiguration = true

    var protocolId = -1
        private set

    /** Set when the rest of the connection is encrypted and can only be passed on. */
    @Volatile
    var encrypted = false
        private set

    @Synchronized
    fun read(clientbound: Boolean, frame: ByteArray): RecordedPacket {
        val data = ByteCursor(decompress(frame))
        val state = if (clientbound) this.clientbound else this.serverbound
        val id = data.varInt()
        val body = data.rest()
        val packet = RecordedPacket(clientbound, state, id, table[state, clientbound, id], body)
        follow(packet)
        return packet
    }

    private fun decompress(frame: ByteArray): ByteArray {
        if (!compressed) return frame
        val cursor = ByteCursor(frame)
        val size = cursor.varInt()
        if (size == 0) return cursor.rest()
        require(size in 1..MAX_PACKET) { "Invalid uncompressed size: $size" }
        val inflater = Inflater()
        try {
            inflater.setInput(cursor.rest())
            val out = ByteArray(size)
            var offset = 0
            while (offset < size) {
                val count = inflater.inflate(out, offset, size - offset)
                require(count > 0) { "Compressed packet is shorter than it says: $offset of $size" }
                offset += count
            }
            return out
        } finally {
            inflater.end()
        }
    }

    private fun follow(packet: RecordedPacket) {
        when (packet.state) {
            RecordedState.HANDSHAKE -> handshake(packet.body)
            RecordedState.STATUS -> Unit
            RecordedState.LOGIN -> login(packet)
            RecordedState.CONFIGURATION -> if (packet.name in CONFIGURATION_DONE) enter(packet.clientbound, RecordedState.PLAY)
            RecordedState.PLAY -> if (packet.name in RECONFIGURE) enter(packet.clientbound, RecordedState.CONFIGURATION)
        }
    }

    private fun handshake(body: ByteArray) {
        val data = ByteCursor(body)
        protocolId = data.varInt()
        data.skip(data.varInt()) // address
        data.skip(2) // port
        val next = if (data.varInt() == 1) RecordedState.STATUS else RecordedState.LOGIN // 3 is a login after a transfer
        hasConfiguration = protocolId >= FIRST_CONFIGURATION || protocolId >= SNAPSHOTS
        clientbound = next
        serverbound = next
        table = names(protocolId)
    }

    private fun login(packet: RecordedPacket) {
        when {
            packet.clientbound && packet.id == ENCRYPTION -> encrypted = true
            packet.clientbound && packet.id == COMPRESSION -> compressed = ByteCursor(packet.body).varInt() >= 0
            packet.clientbound && packet.id == SUCCESS -> {
                clientbound = if (hasConfiguration) RecordedState.CONFIGURATION else RecordedState.PLAY
                if (!hasConfiguration) serverbound = RecordedState.PLAY
            }
            !packet.clientbound && packet.id == LOGIN_CONFIRMED && hasConfiguration -> serverbound = RecordedState.CONFIGURATION
        }
    }

    private fun enter(clientbound: Boolean, state: RecordedState) {
        if (clientbound) this.clientbound = state else this.serverbound = state
    }

    companion object {
        const val MAX_PACKET = 1 shl 23
        private const val FIRST_CONFIGURATION = 764 // 1.20.2
        private const val SNAPSHOTS = 0x40000000
        private const val ENCRYPTION = 1
        private const val SUCCESS = 2
        private const val COMPRESSION = 3
        private const val LOGIN_CONFIRMED = 3

        // Minosoft's name, then Minecraft's
        private val CONFIGURATION_DONE = setOf("ready", "finish_configuration")
        private val RECONFIGURE = setOf("reconfigure", "start_configuration", "configuration_acknowledged")
    }
}

internal class ByteCursor(private val data: ByteArray) {
    private var offset = 0

    fun varInt(): Int {
        var value = 0
        for (shift in 0 until 35 step 7) {
            require(offset < data.size) { "Packet ends inside a number." }
            val byte = data[offset++].toInt()
            value = value or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return value
        }
        throw IllegalArgumentException("Number is longer than five bytes.")
    }

    fun skip(count: Int) {
        require(count >= 0 && count <= data.size - offset) { "Packet is too short." }
        offset += count
    }

    fun text(): String {
        val length = varInt()
        val start = offset
        skip(length)
        return String(data, start, length, Charsets.UTF_8)
    }

    fun rest(): ByteArray = data.copyOfRange(offset, data.size).also { offset = data.size }
}

internal fun varInt(value: Int): ByteArray {
    val out = ByteArrayOutputStream(5)
    var rest = value
    while (rest and 0x7F.inv() != 0) {
        out.write((rest and 0x7F) or 0x80)
        rest = rest ushr 7
    }
    out.write(rest)
    return out.toByteArray()
}
