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
import de.bixilon.minosoft.gui.rendering.util.ScheduledRenderFrameState

internal object ScheduledFrameStateJson {
    fun json(state: ScheduledRenderFrameState) = DebugJson.MAPPER.createObjectNode().apply {
        state.sceneProbe?.let { set<JsonNode>("sceneProbe", DebugJson.MAPPER.valueToTree(it)) }
        put("dimension", state.dimension)
        putObject("playerPose").apply {
            put("x", state.playerX); put("y", state.playerY); put("z", state.playerZ)
            put("yaw", state.yaw); put("pitch", state.pitch)
        }
        putObject("absoluteEye").apply { put("x", state.eyeX); put("y", state.eyeY); put("z", state.eyeZ) }
        putObject("renderOrigin").apply {
            put("x", state.renderOriginX); put("y", state.renderOriginY); put("z", state.renderOriginZ)
        }
        put("worldTime", state.worldTime)
        put("worldAge", state.worldAge)
        put("shaderGeneration", state.shaderGeneration)
        put("shaderFingerprint", state.shaderFingerprint)
        state.nativeOwnershipRevision?.let { put("nativeOwnershipRevision", it) }
        state.nearStorageRevision?.let { put("nearStorageRevision", it) }
        state.nearPublicationRevision?.let { put("nearPublicationRevision", it) }
        state.distantSourceRevision?.let { put("distantSourceRevision", it) }
        state.distantPublicationRevision?.let { put("distantPublicationRevision", it) }
        state.distantCoverageRevision?.let { put("distantCoverageRevision", it) }
    }

}
