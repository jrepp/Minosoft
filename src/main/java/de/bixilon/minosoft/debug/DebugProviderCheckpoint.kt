/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */


package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.gui.rendering.RenderContext
import java.util.UUID

/** Provider state is compared as one coherent configuration before rollback. Render-thread only. */
class DebugProviderCheckpoint {
    private class Entry(val context: RenderContext, val owner: String, val read: () -> ObjectNode, val restore: (ObjectNode) -> Unit) {
        val token = UUID.randomUUID().toString()
        val journal = DebugStateJournal<ObjectNode>({ read() }, { restore(it) }, { boundedState(it) })
        var cleanup: AutoCloseable? = null
    }
    private var active: Entry? = null

    fun handle(context: RenderContext, request: DebugRequestContext, body: JsonNode,
               read: () -> ObjectNode, apply: (JsonNode) -> Unit, restore: (ObjectNode) -> Unit): DebugOperationResult {
        if (!body.isObject || body.properties().any { it.key !in setOf("action", "token", "values") }) invalid("unsupported checkpoint fields")
        val action = body.path("action").asText()
        if (action == "capture") {
            if (body.has("token") || body.has("values")) invalid("capture accepts only action")
            if (active != null) throw DebugOperationException("state_conflict", "provider checkpoint already active")
            val entry = Entry(context, request.connectionId(), read, restore)
            val response = state(entry).put("status", "captured")
            active = entry
            synchronized(checkpoints) { checkpoints.add(this) }
            try { entry.cleanup = request.onConnectionClose { context.queue += { if (active === entry) restore(entry) } } }
            catch (failure: Exception) { active = null; synchronized(checkpoints) { checkpoints.remove(this) }; throw failure }
            return DebugOperationResult.json(response)
        }
        val entry = active ?: throw DebugOperationException("not_found", "no provider checkpoint")
        if (entry.owner != request.connectionId() || body.path("token").asText() != entry.token) throw DebugOperationException("state_conflict", "checkpoint owner/token mismatch")
        if (entry.context !== context) throw DebugOperationException("generation_changed", "provider checkpoint render context retired")
        return DebugOperationResult.json(when (action) {
            "inspect" -> { if (body.has("values")) invalid("inspect accepts no values"); state(entry) }
            "restore" -> { if (body.has("values")) invalid("restore accepts no values"); restore(entry) }
            "apply" -> {
                if (!body.path("values").isObject) invalid("values must be an object")
                entry.journal.mutate { apply(body.path("values")) }
                state(entry).put("status", "applied")
            }
            else -> invalid("action must be capture, inspect, apply or restore")
        })
    }
    fun close(context: RenderContext) { active?.takeIf { it.context === context }?.let { restore(it) } }
    private fun restore(entry: Entry): ObjectNode {
        val result = DebugJson.MAPPER.createObjectNode().put("token", entry.token).put("frame", entry.context.frameNumber)
        try {
            val conflict = entry.journal.restore() == DebugStateJournal.RestoreStatus.CONFLICT
            return result.put("conflict", conflict).put("status", if (conflict) "conflict" else "restored")
        } finally { active = null; synchronized(checkpoints) { checkpoints.remove(this) }; entry.cleanup?.close() }
    }
    private fun state(entry: Entry): ObjectNode = DebugJson.MAPPER.createObjectNode().apply {
        put("token", entry.token); put("frame", entry.context.frameNumber)
        set<ObjectNode>("original", entry.journal.original())
        set<ObjectNode>("expected", entry.journal.expected())
        set<ObjectNode>("current", entry.journal.current())
    }
    companion object {
        private val checkpoints = mutableSetOf<DebugProviderCheckpoint>()
        fun closeAll(context: RenderContext) {
            val owned = synchronized(checkpoints) { checkpoints.toList() }
            var failure: Exception? = null
            owned.forEach { checkpoint ->
                try { checkpoint.close(context) }
                catch (error: Exception) { failure?.addSuppressed(error) ?: run { failure = error } }
            }
            failure?.let { throw it }
        }
        private fun boundedState(state: ObjectNode): ObjectNode {
            if (DebugJson.MAPPER.writeValueAsBytes(state).size > 65536) throw DebugOperationException("limit_exceeded", "provider checkpoint exceeds 64 KiB")
            return state.deepCopy()
        }
        private fun invalid(message: String): Nothing = throw DebugOperationException("invalid_request", message)
        fun descriptor(values: ObjectNode): DebugOperationDescriptor {
            val schema = DebugJson.MAPPER.createObjectNode().put("type", "object").put("additionalProperties", false)
            val properties = schema.putObject("properties")
            properties.putObject("action").put("type", "string").putArray("enum").add("capture").add("apply").add("inspect").add("restore")
            properties.putObject("token").put("type", "string").put("maxLength", 36)
            properties.set<ObjectNode>("values", values)
            schema.putArray("required").add("action")
            return DebugOperationDescriptor.builder("Connection-owned provider configuration checkpoint; atomic compare-and-restore preserves intervening changes.")
                .role(DebugOperationDescriptor.Role.CLIENT).ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER)
                .effect(DebugOperationDescriptor.Effect.MUTATION).requestSchema(schema)
                .responseSchema(DebugJson.MAPPER.createObjectNode().put("type", "object").put("additionalProperties", true))
                .restoration(DebugOperationDescriptor.Restoration.sameOperation("token")).build()
        }
    }
}
