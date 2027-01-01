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

import com.fasterxml.jackson.databind.JsonNode

/** Packet names by state, direction and ID. Login and status packets kept their IDs since 1.20.2, so those are always known. */
class PacketNames private constructor(private val names: Map<Key, Map<Int, String>>) {
    private data class Key(val state: RecordedState, val clientbound: Boolean)

    operator fun get(state: RecordedState, clientbound: Boolean, id: Int): String? = names[Key(state, clientbound)]?.get(id) ?: COMMON[Key(state, clientbound)]?.getOrNull(id)

    companion object {
        private val COMMON = mapOf(
            Key(RecordedState.HANDSHAKE, false) to listOf("handshake"),
            Key(RecordedState.STATUS, true) to listOf("status_response", "pong"),
            Key(RecordedState.STATUS, false) to listOf("status_request", "ping"),
            Key(RecordedState.LOGIN, true) to listOf("kick", "encryption", "success", "compression", "channel", "cookie_request"),
            Key(RecordedState.LOGIN, false) to listOf("start", "encryption", "channel", "configure", "cookie_response"),
        )
        val NONE = PacketNames(emptyMap())

        /** Minecraft's own list, which its data generator writes since 1.21 (`--reports`, packets.json). */
        fun ofReport(report: JsonNode): PacketNames = of { state, clientbound ->
            val packets = report.path(state.name.lowercase()).path(if (clientbound) "clientbound" else "serverbound")
            packets.properties().asSequence().associate { (name, packet) -> packet.path("protocol_id").asInt() to name.removePrefix("minecraft:") }
        }

        /** Minosoft's own table, `mapping/versions.json`. Returns null if it does not have the protocol. */
        fun ofVersions(versions: JsonNode, protocolId: Int): PacketNames? {
            val version = versions.properties().asSequence().firstOrNull { (id, data) -> data.path("protocol_id").asInt(id.toInt()) == protocolId }?.value ?: return null
            var packets = version.path("packets")
            while (packets.isInt) packets = versions.path(packets.asText()).path("packets")
            return of { state, clientbound ->
                val direction = packets.path(if (clientbound) "s2c" else "c2s")
                val list = if (direction.isArray && state == RecordedState.PLAY) direction else direction.path(state.name.lowercase())
                list.withIndex().associate { (id, name) -> id to name.asText() }
            }
        }

        private fun of(load: (RecordedState, Boolean) -> Map<Int, String>) = PacketNames(
            listOf(RecordedState.CONFIGURATION, RecordedState.PLAY).flatMap { state -> listOf(Key(state, true), Key(state, false)) }
                .associateWith { load(it.state, it.clientbound) }
        )
    }
}
