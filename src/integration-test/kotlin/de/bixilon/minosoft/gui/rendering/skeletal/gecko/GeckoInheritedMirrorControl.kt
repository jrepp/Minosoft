/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.util.json.Jackson

/** Test-only alternative that materializes omitted cube flags under mirrored bones. */
internal object GeckoInheritedMirrorControl {
    data class Result(val geometry: ByteArray, val changedPaths: List<String>)

    fun derive(input: ByteArray): Result? {
        val document = Jackson.MAPPER.readTree(input) as? ObjectNode ?: return null
        val geometries = document["minecraft:geometry"]?.takeIf { it.isArray } ?: return null
        val changed = mutableListOf<String>()
        geometries.forEachIndexed { modelIndex, model ->
            model["bones"]?.forEachIndexed bones@ { boneIndex, bone ->
                if (bone["mirror"]?.isBoolean != true || !bone["mirror"].booleanValue()) return@bones
                bone["cubes"]?.forEachIndexed { cubeIndex, cube ->
                    if (cube is ObjectNode && !cube.has("mirror")) {
                        require(changed.size < 4096) { "Mirror control exceeds cube limit" }
                        cube.put("mirror", true)
                        changed += "geometry.models[$modelIndex].bones[$boneIndex].cubes[$cubeIndex].mirror"
                    }
                }
            }
        }
        if (changed.isEmpty()) return null
        return Result(Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(document), changed)
    }
}
