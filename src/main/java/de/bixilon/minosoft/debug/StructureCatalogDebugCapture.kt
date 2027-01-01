/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.data.world.structure.BlockStructureCatalog
import de.bixilon.minosoft.gui.rendering.RenderContext
import java.util.concurrent.CompletableFuture

/** Inspect normalized structure descriptions through the shared catalog, independently of any importer. */
object StructureCatalogDebugCapture {
    val DESCRIPTOR: DebugOperationDescriptor = DebugOperationDescriptor.builder("Read a bounded page of native structure templates and aggregate palette counts.")
        .role(DebugOperationDescriptor.Role.CLIENT)
        .ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER)
        .effect(DebugOperationDescriptor.Effect.READ_ONLY)
        .requestSchema(DebugJson.MAPPER.readTree("""{"type":"object","properties":{"offset":{"type":"integer","minimum":0,"maximum":256},"limit":{"type":"integer","minimum":1,"maximum":64}},"additionalProperties":false}""") as ObjectNode)
        .responseSchema(DebugJson.MAPPER.readTree("""{"type":"object","additionalProperties":true}""") as ObjectNode)
        .restoration(DebugOperationDescriptor.Restoration.none())
        .attachment(DebugOperationDescriptor.Attachment.none()).build()

    fun register(registry: DebugOperationRegistry,
        onRender: ((RenderContext) -> DebugOperationResult) -> CompletableFuture<DebugOperationResult>): AutoCloseable =
        registry.register("client", "world.structures.inspect", DESCRIPTOR) { _, body ->
            onRender { context -> DebugOperationResult.json(capture(context.session.registries.structures.snapshot(), body)) }
        }

    fun capture(snapshot: BlockStructureCatalog.Snapshot, body: JsonNode): ObjectNode {
        if (!body.isObject || body.fieldNames().asSequence().any { it != "offset" && it != "limit" }) {
            throw DebugOperationException("invalid_request", "Expected offset and limit only")
        }
        fun integer(name: String, default: Int, range: IntRange): Int {
            val value = body[name] ?: return default
            if (!value.isIntegralNumber || !value.canConvertToInt() || value.intValue() !in range) throw DebugOperationException("invalid_request", "Invalid $name")
            return value.intValue()
        }
        val offset = integer("offset", 0, 0..256)
        val limit = integer("limit", 16, 1..64)
        require(snapshot.structures.size <= 256 && snapshot.structures.values.sumOf { it.parts.size } <= 65_536) { "Structure snapshot exceeds catalog budgets." }
        val entries = snapshot.structures.entries.sortedBy { it.key.toString() }
        val start = minOf(offset, entries.size)
        val end = minOf(start + limit, entries.size)
        return DebugJson.MAPPER.createObjectNode().apply {
            put("schema", 1); put("revision", snapshot.revision); put("total", entries.size)
            put("totalParts", entries.sumOf { it.value.parts.size })
            put("totalNbtParts", entries.sumOf { it.value.parts.count { part -> part.nbt != null } })
            put("offset", offset); put("returned", end - start); put("hasMore", end < entries.size)
            putArray("structures").apply {
                for ((id, structure) in entries.subList(start, end)) addObject().apply {
                    put("id", id.toString()); put("sizeX", structure.sizeX); put("sizeY", structure.sizeY); put("sizeZ", structure.sizeZ)
                    put("parts", structure.parts.size); put("nbtParts", structure.parts.count { it.nbt != null })
                }
            }
        }
    }
}
