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
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Bounded, palette-compressed copy of a box of loaded client blocks. */
internal object WorldBlockSample {
    private const val MAX_BLOCKS = 32768

    fun sample(session: PlaySession, body: JsonNode): DebugOperationResult {
        val minNode = body.path("min")
        val maxNode = body.path("max")
        if (!minNode.isObject || !maxNode.isObject) throw DebugOperationException("invalid_request", "min and max block coordinates are required")
        val min = BlockPositionDebugJson.parse(minNode)
        val max = BlockPositionDebugJson.parse(maxNode)
        val sx = max.x.toLong() - min.x + 1
        val sy = max.y.toLong() - min.y + 1
        val sz = max.z.toLong() - min.z + 1
        val volume = checkedBlockVolume(sx, sy, sz)

        val palette = linkedMapOf<String, Int>()
        val indices = ArrayList<Int>(volume)
        val blockLight = ArrayList<Int>(volume)
        val skyLight = ArrayList<Int>(volume)
        var notLoaded = 0
        session.world.lock.acquired {
            for (y in min.y..max.y) for (z in min.z..max.z) for (x in min.x..max.x) {
                val position = BlockPosition(x, y, z)
                val chunk = session.world.chunks[position.chunkPosition]
                val state = chunk?.get(position.inChunkPosition)
                val name = if (chunk == null) {
                    notLoaded++; "minosoft:not_loaded"
                } else if (state == null) {
                    "minecraft:air"
                } else buildString {
                    append(state.block.identifier)
                    if (state.properties.isNotEmpty()) append(state.properties.entries.sortedBy { it.key.toString() }.joinToString(",", "[", "]") {
                        "${it.key.toString().lowercase()}=${it.value.toString().lowercase()}"
                    })
                }
                val light = chunk?.light?.get(position.inChunkPosition)
                blockLight += light?.block ?: 0
                skyLight += light?.sky ?: 0
                indices += palette.getOrPut(name) { palette.size }
            }
        }
        val result = DebugJson.MAPPER.createObjectNode()
        result.set<ObjectNode>("min", BlockPositionDebugJson.toJson(min)); result.set<ObjectNode>("max", BlockPositionDebugJson.toJson(max))
        result.put("order", "y,z,x"); result.put("volume", volume); result.put("notLoaded", notLoaded)
        val paletteJson = result.putArray("palette")
        palette.keys.forEach(paletteJson::add)
        val runs = result.putArray("runs")
        var index = 0
        while (index < indices.size) {
            val value = indices[index]
            var count = 1
            while (index + count < indices.size && indices[index + count] == value) count++
            runs.addArray().add(value).add(count)
            index += count
        }
        val blockLightJson = result.putArray("blockLight")
        blockLight.forEach(blockLightJson::add)
        val skyLightJson = result.putArray("skyLight")
        skyLight.forEach(skyLightJson::add)
        return DebugOperationResult.json(result)
    }

    private fun checkedBlockVolume(sx: Long, sy: Long, sz: Long): Int {
        val maximum = MAX_BLOCKS.toLong()
        if (sx !in 1..maximum || sy !in 1..maximum || sz !in 1..maximum) {
            throw DebugOperationException("limit_exceeded", "block sample must contain 1..$MAX_BLOCKS blocks")
        }
        val area = sx * sy
        if (area > maximum || sz > maximum / area) {
            throw DebugOperationException("limit_exceeded", "block sample must contain 1..$MAX_BLOCKS blocks")
        }
        return (area * sz).toInt()
    }
}
