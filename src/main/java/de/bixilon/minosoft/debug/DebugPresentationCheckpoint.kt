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
import de.bixilon.minosoft.data.world.time.WorldTime
import de.bixilon.minosoft.data.world.weather.WorldWeather
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.camera.arm.ArmRenderer
import de.bixilon.minosoft.gui.rendering.chunk.border.world.WorldBorderRenderer
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.particle.ParticleRenderer
import de.bixilon.minosoft.gui.rendering.sky.clouds.CloudRenderer
import java.util.UUID

/** One connection-owned presentation journal. All reads, writes and cleanup run on the render owner. */
class DebugPresentationCheckpoint {
    private class Field(read: () -> Any?, val write: (Any?) -> Unit) {
        val journal = DebugStateJournal<Any?>({ read() }, { write(it) }, { it })
    }
    private class Checkpoint(val token: String, val owner: String, val context: RenderContext, val fields: Map<String, Field>) {
        var cleanup: AutoCloseable? = null
    }
    private var active: Checkpoint? = null

    fun handle(context: RenderContext, request: DebugRequestContext, body: JsonNode): DebugOperationResult {
        fields(body, setOf("action", "token", "values"))
        val action = body.path("action").asText()
        if (action == "capture") {
            if (body.has("token") || body.has("values")) invalid("capture accepts only action")
            if (active != null) throw DebugOperationException("state_conflict", "a presentation checkpoint already owns this render context")
            val checkpoint = Checkpoint(UUID.randomUUID().toString(), request.connectionId(), context, captureFields(context))
            val response = state(checkpoint).put("status", "captured")
            active = checkpoint
            try {
                checkpoint.cleanup = request.onConnectionClose {
                    context.queue += { if (active === checkpoint) restore(checkpoint) }
                }
            } catch (failure: Exception) { active = null; throw failure }
            return DebugOperationResult.json(response)
        }
        val checkpoint = active ?: throw DebugOperationException("not_found", "no active presentation checkpoint")
        if (body.path("token").asText() != checkpoint.token || request.connectionId() != checkpoint.owner) {
            throw DebugOperationException("state_conflict", "checkpoint belongs to another connection or token")
        }
        if (checkpoint.context !== context) throw DebugOperationException("generation_changed", "checkpoint render context retired")
        return DebugOperationResult.json(when (action) {
            "inspect" -> { if (body.has("values")) invalid("inspect accepts no values"); state(checkpoint) }
            "restore" -> { if (body.has("values")) invalid("restore accepts no values"); restore(checkpoint) }
            "apply" -> apply(checkpoint, body.path("values"))
            else -> invalid("action must be capture, apply, inspect or restore")
        })
    }

    fun close(context: RenderContext) {
        active?.takeIf { it.context === context }?.let { restore(it) }
    }

    private fun captureFields(context: RenderContext): Map<String, Field> = buildMap {
        context.renderer[GUIRenderer]?.let { renderer -> put("hudEnabled", Field({ renderer.hud.enabled }, { renderer.hud.enabled = it as Boolean })) }
        context.renderer[EntitiesRenderer]?.let { renderer ->
            put("hitboxesEnabled", Field({ renderer.features.hitbox.enabled }, { renderer.features.hitbox.enabled = it as Boolean }))
            put("entitiesSuppressed", Field({ renderer.referenceSuppressed }, { renderer.referenceSuppressed = it as Boolean }))
        }
        context.renderer[CloudRenderer]?.let { renderer -> put("cloudsSuppressed", Field({ renderer.referenceSuppressed }, { renderer.referenceSuppressed = it as Boolean })) }
        context.renderer[WorldBorderRenderer]?.let { renderer -> put("worldBorderSuppressed", Field({ renderer.referenceSuppressed }, { renderer.referenceSuppressed = it as Boolean })) }
        context.renderer[ParticleRenderer]?.let { renderer -> put("particlesSuppressed", Field({ renderer.referenceSuppressed }, { renderer.referenceSuppressed = it as Boolean })) }
        context.renderer[ArmRenderer]?.let { renderer -> put("armSuppressed", Field({ renderer.referenceSuppressed }, { renderer.referenceSuppressed = it as Boolean })) }
        put("worldRenderScale", Field({ context.framebuffer.main.referenceWorldScale }, { context.framebuffer.main.referenceWorldScale = it as Float? }))
        put("backgroundThrottle", Field({ context.backgroundThrottleOverride }, { context.backgroundThrottleOverride = it as Boolean? }))
        val world = context.session.world
        put("timeOfDay", Field({ world.presentationTimeOverride }, { world.presentationTimeOverride = it as WorldTime? }))
        put("clearWeather", Field({ world.presentationWeatherOverride }, { world.presentationWeatherOverride = it as WorldWeather? }))
    }

    private fun apply(checkpoint: Checkpoint, values: JsonNode): ObjectNode {
        fields(values, checkpoint.fields.keys)
        if (values.isEmpty) invalid("values must contain at least one presentation field")
        // Validate every proposed value and expected state before the first write.
        val proposed = values.properties().associate { (key, value) ->
            val field = checkpoint.fields.getValue(key)
            try {
                field.journal.requireOwned()
            } catch (conflict: DebugOperationException) {
                throw DebugOperationException("state_conflict", "presentation field changed: $key")
            }
            key to when (key) {
                "worldRenderScale" -> {
                    if (value.isNull) null else {
                        if (!value.isNumber || !value.asDouble().isFinite() || value.asDouble() !in 0.25..1.0) invalid("worldRenderScale must be null or finite in 0.25..1.0")
                        value.floatValue()
                    }
                }
                "timeOfDay" -> {
                    if (!value.isIntegralNumber || !value.canConvertToInt() || value.asInt() !in 0..23999) invalid("timeOfDay must be 0..23999")
                    WorldTime(value.asInt(), checkpoint.context.session.world.time.age)
                }
                "clearWeather" -> { if (!value.isBoolean || !value.asBoolean()) invalid("clearWeather must be true"); WorldWeather.SUNNY }
                "backgroundThrottle" -> { if (!value.isBoolean && !value.isNull) invalid("backgroundThrottle must be boolean or null"); if (value.isNull) null else value.asBoolean() }
                else -> { if (!value.isBoolean) invalid("$key must be boolean"); value.asBoolean() }
            }
        }
        proposed.forEach { (key, value) ->
            val field = checkpoint.fields.getValue(key)
            field.journal.mutate { field.write(value) }
        }
        return state(checkpoint).put("status", "applied")
    }

    private fun restore(checkpoint: Checkpoint): ObjectNode {
        val result = DebugJson.MAPPER.createObjectNode().put("token", checkpoint.token).put("frame", checkpoint.context.frameNumber)
        var conflict = false
        val restored = result.putArray("fields")
        checkpoint.fields.forEach { (name, field) ->
            val changed = field.journal.changed()
            try {
                val status = field.journal.restore()
                if (changed) {
                    val item = restored.addObject().put("name", name)
                    if (status == DebugStateJournal.RestoreStatus.CONFLICT) {
                        conflict = true
                        item.put("status", "conflict")
                    } else {
                        item.put("status", "restored")
                    }
                }
            } catch (failure: Exception) {
                if (changed) {
                    conflict = true
                    restored.addObject().put("name", name).put("status", "failed")
                        .put("error", failure.javaClass.simpleName)
                }
            }
        }
        active = null
        try {
            checkpoint.cleanup?.close()
        } catch (failure: Exception) {
            conflict = true
            result.put("cleanupStatus", "failed").put("cleanupError", failure.javaClass.simpleName)
        }
        return result.put("conflict", conflict).put("status", if (conflict) "conflict" else "restored")
    }

    private fun state(checkpoint: Checkpoint): ObjectNode = DebugJson.MAPPER.createObjectNode().apply {
        put("token", checkpoint.token)
        put("frame", checkpoint.context.frameNumber)
        val original = putObject("original")
        val expected = putObject("expected")
        val current = putObject("current")
        checkpoint.fields.forEach { (name, field) ->
            original.set<JsonNode>(name, json(field.journal.original()))
            expected.set<JsonNode>(name, json(field.journal.expected()))
            current.set<JsonNode>(name, json(field.journal.current()))
        }
    }

    private fun json(value: Any?): JsonNode = when (value) {
        is WorldTime -> DebugJson.MAPPER.createObjectNode().put("time", value.time).put("age", value.age)
        is WorldWeather -> DebugJson.MAPPER.createObjectNode().put("rain", value.rain).put("thunder", value.thunder)
        else -> DebugJson.MAPPER.valueToTree(value)
    }

    companion object {
        private fun invalid(message: String): Nothing = throw DebugOperationException("invalid_request", message)
        private fun fields(node: JsonNode, allowed: Set<String>) {
            if (!node.isObject) invalid("expected object")
            node.properties().forEach { if (it.key !in allowed) invalid("unsupported field: ${it.key}") }
        }
        fun descriptor(): DebugOperationDescriptor {
            val schema = DebugJson.MAPPER.createObjectNode().put("type", "object").put("additionalProperties", false)
            val properties = schema.putObject("properties")
            properties.putObject("action").put("type", "string").putArray("enum").add("capture").add("apply").add("inspect").add("restore")
            properties.putObject("token").put("type", "string").put("maxLength", 36)
            val valueProperties = properties.putObject("values").put("type", "object").put("additionalProperties", false).putObject("properties")
            for (name in listOf("hudEnabled", "hitboxesEnabled", "cloudsSuppressed", "worldBorderSuppressed", "entitiesSuppressed", "particlesSuppressed", "armSuppressed", "clearWeather")) valueProperties.putObject(name).put("type", "boolean")
            valueProperties.putObject("backgroundThrottle").put("type", "any").put("description", "Boolean override or null to use the profile")
            valueProperties.putObject("worldRenderScale").put("type", "any").put("description", "Number in 0.25..1.0 or null to use the quality profile")
            valueProperties.putObject("timeOfDay").put("type", "integer").put("minimum", 0).put("maximum", 23999)
            schema.putArray("required").add("action")
            return DebugOperationDescriptor.builder("Connection-owned presentation checkpoint with per-field compare-and-restore; GUI stack clearing is a separate transient action.")
                .role(DebugOperationDescriptor.Role.CLIENT).ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER)
                .effect(DebugOperationDescriptor.Effect.MUTATION).requestSchema(schema)
                .responseSchema(DebugJson.MAPPER.createObjectNode().put("type", "object").put("additionalProperties", true))
                .restoration(DebugOperationDescriptor.Restoration.sameOperation("token")).build()
        }
    }
}
