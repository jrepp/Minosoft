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
import de.bixilon.minosoft.data.world.positions.BlockPosition

internal object BlockPositionDebugJson {
    fun parse(node: JsonNode): BlockPosition {
        val fields = listOf("x", "y", "z")
        if (fields.any { node[it]?.isIntegralNumber != true || !node[it].canConvertToInt() }) {
            throw DebugOperationException("invalid_request", "invalid block coordinate")
        }
        return BlockPosition(node["x"].intValue(), node["y"].intValue(), node["z"].intValue())
    }

    fun toJson(position: BlockPosition) = DebugJson.MAPPER.createObjectNode().apply {
        put("x", position.x); put("y", position.y); put("z", position.z)
    }
}
