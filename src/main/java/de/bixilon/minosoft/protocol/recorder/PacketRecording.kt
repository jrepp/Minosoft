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

import de.bixilon.minosoft.util.json.Jackson
import java.io.Closeable
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE

/** `packets.jsonl` has one line per packet, and `packets.bin` its contents at the offset that the line gives. */
class PacketRecording(directory: Path) : Closeable {
    private val started = System.nanoTime()
    private val index = Files.newBufferedWriter(Files.createDirectories(directory).resolve("packets.jsonl"), CREATE_NEW, WRITE)
    private val bodies = Files.newOutputStream(directory.resolve("packets.bin"), CREATE_NEW, WRITE).buffered()
    private val counts = sortedMapOf<String, Int>()
    private var offset = 0L
    private var closed = false

    @Synchronized
    fun add(packet: RecordedPacket) {
        if (closed) return
        val direction = if (packet.clientbound) "s2c" else "c2s"
        val state = packet.state.name.lowercase()
        val line = linkedMapOf<String, Any?>(
            "ms" to (System.nanoTime() - started) / 1_000_000, "direction" to direction, "state" to state,
            "id" to packet.id, "name" to packet.name, "offset" to offset, "size" to packet.body.size,
        )
        if (packet.name in CHANNELS && packet.state >= RecordedState.CONFIGURATION) line["channel"] = runCatching { ByteCursor(packet.body).text() }.getOrNull()
        write(line)
        bodies.write(packet.body)
        offset += packet.body.size
        counts.merge("$state $direction ${packet.name ?: "unknown 0x%02x".format(packet.id)}", 1, Int::plus)
    }

    @Synchronized
    fun note(text: String) {
        if (!closed) write(mapOf("ms" to (System.nanoTime() - started) / 1_000_000, "note" to text))
    }

    @Synchronized
    fun summary(): Map<String, Int> = counts.toMap()

    private fun write(line: Map<String, Any?>) {
        index.write(Jackson.MAPPER.writeValueAsString(line))
        index.newLine()
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        index.use { bodies.close() }
    }

    private companion object {
        val CHANNELS = setOf("channel", "custom_payload")
    }
}
