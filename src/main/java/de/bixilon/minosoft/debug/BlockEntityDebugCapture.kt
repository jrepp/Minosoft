/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.ChunkRenderer
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRendererInspectable

internal object BlockEntityDebugCapture {
    fun sample(context: RenderContext, body: JsonNode): DebugOperationResult {
        data class Sample(val type: String, val current: Boolean, val model: String?, val drawCalls: Long?, val facing: String?, val localDraws: Long?, val localFallbacks: Long?)
        val position = BlockPositionDebugJson.parse(body)
        val world = context.session.world
        val entity = world.lock.acquired { world.getBlockEntity(position) }
        val visible = context.renderer[ChunkRenderer]?.visibility?.meshes
        val renderers = visible?.lock?.locked {
            visible.entities.filter { it.entity.position == position }.map { renderer ->
                val inspection = (renderer as? BlockEntityRendererInspectable)?.inspect()
                val facing = renderer.entity.state.properties.entries.firstOrNull { it.key.name == "facing" }?.value?.toString()?.lowercase()
                Sample(renderer.javaClass.simpleName, renderer.entity === entity, inspection?.modelSource, inspection?.drawCalls, facing, inspection?.localPositionDrawCalls, inspection?.localPositionFallbackCalls)
            }
        }.orEmpty()
        val result = DebugJson.MAPPER.createObjectNode().apply {
            set<ObjectNode>("position", BlockPositionDebugJson.toJson(position))
            put("frame", context.frameNumber)
            if (entity == null) putNull("entityType") else put("entityType", entity.javaClass.simpleName)
            putArray("visibleRenderers").also { list ->
                renderers.forEach { (type, current, model, drawCalls, facing, localDraws, localFallbacks) -> list.addObject().apply {
                    put("type", type); put("currentEntity", current)
                    if (model == null) putNull("model") else put("model", model)
                    if (drawCalls == null) putNull("drawCalls") else put("drawCalls", drawCalls)
                    if (facing == null) putNull("facing") else put("facing", facing)
                    if (localDraws == null) putNull("localPositionDrawCalls") else put("localPositionDrawCalls", localDraws)
                    if (localFallbacks == null) putNull("localPositionFallbackCalls") else put("localPositionFallbackCalls", localFallbacks)
                } }
            }
        }
        return DebugOperationResult.json(result)
    }
}
