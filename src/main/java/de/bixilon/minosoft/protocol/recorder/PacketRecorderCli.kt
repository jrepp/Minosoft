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
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.net.InetSocketAddress
import java.nio.file.Path
import kotlin.io.path.inputStream

object PacketRecorderCli {
    private const val USAGE = "Usage: PacketRecorderCli LISTEN_PORT SERVER_HOST:PORT OUTPUT_DIRECTORY [PACKETS_JSON]"

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size in 3..4) { USAGE }
        val address = args[1].substringBeforeLast(':', "").also { require(it.isNotEmpty()) { USAGE } }
        val server = InetSocketAddress(address, args[1].substringAfterLast(':').toInt())
        val report = args.getOrNull(3)?.let { path -> Path.of(path).inputStream().use { PacketNames.ofReport(Jackson.MAPPER.readTree(it)) } }
        val versions = requireNotNull(PacketRecorderCli::class.java.getResourceAsStream("/assets/minosoft/mapping/versions.json")).use { Jackson.MAPPER.readTree(it) }

        PacketRecorder(args[0].toInt(), server, Path.of(args[2]), ::print) { protocol ->
            report ?: PacketNames.ofVersions(versions, protocol) ?: PacketNames.NONE.also {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "No packet names for protocol $protocol. Pass the packets.json of that version." }
            }
        }.use { recorder ->
            Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "Recording 127.0.0.1:${recorder.port} -> $server" }
            recorder.run()
        }
    }

    private fun print(recording: PacketRecording) {
        for ((packet, count) in recording.summary()) Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "%6d  %s".format(count, packet) }
    }
}
