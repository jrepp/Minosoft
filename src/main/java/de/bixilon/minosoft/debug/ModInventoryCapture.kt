/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.modding.api.ModPackInventory

/** Paginated immutable inventory shared by source adapters, UI and tooling. */
internal object ModInventoryCapture {
    val DESCRIPTOR: DebugOperationDescriptor = DebugOperationDescriptor.builder("Read a bounded page of the active normalized mod-pack inventory.")
        .role(DebugOperationDescriptor.Role.CLIENT)
        .ownerThread(DebugOperationDescriptor.OwnerThread.IMMUTABLE_SNAPSHOT)
        .effect(DebugOperationDescriptor.Effect.READ_ONLY)
        .requestSchema(DebugJson.MAPPER.readTree("""{"type":"object","properties":{"offset":{"type":"integer","minimum":0,"maximum":4096},"limit":{"type":"integer","minimum":1,"maximum":128}},"additionalProperties":false}""") as ObjectNode)
        .responseSchema(DebugJson.MAPPER.readTree("""{"type":"object","additionalProperties":true}""") as ObjectNode)
        .restoration(DebugOperationDescriptor.Restoration.none())
        .attachment(DebugOperationDescriptor.Attachment.none())
        .build()

    fun capture(body: JsonNode): ObjectNode {
        if (!body.isObject || body.fieldNames().asSequence().any { it != "offset" && it != "limit" }) {
            throw DebugOperationException("invalid_request", "Expected offset and limit fields only")
        }
        val offset = integer(body, "offset", 0, 0..4096)
        val limit = integer(body, "limit", 64, 1..128)
        val snapshot = ModPackInventory.current()
        val total = snapshot?.mods?.size ?: 0
        val start = minOf(offset, total)
        val end = minOf(start + limit, total)
        return DebugJson.MAPPER.createObjectNode().apply {
            put("active", snapshot != null)
            if (snapshot == null) putNull("pack") else putObject("pack").apply {
                put("id", snapshot.id); put("name", snapshot.name)
                put("source", snapshot.sourceName); put("fingerprint", snapshot.fingerprint)
            }
            put("offset", offset); put("total", total); put("returned", end - start); put("hasMore", end < total)
            putArray("mods").apply {
                for (entry in snapshot?.mods?.subList(start, end).orEmpty()) addObject().apply {
                    put("id", entry.id); put("name", entry.name); put("version", entry.version)
                    put("availability", entry.availability.name.lowercase())
                    putArray("notes").apply { for (note in entry.notes) add(note) }
                }
            }
        }
    }

    private fun integer(body: JsonNode, key: String, default: Int, range: IntRange): Int {
        val value = body[key] ?: return default
        if (!value.isIntegralNumber || !value.canConvertToInt() || value.intValue() !in range) {
            throw DebugOperationException("invalid_request", "$key must be an integer in ${range.first}..${range.last}")
        }
        return value.intValue()
    }
}
