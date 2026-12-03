/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.shader.pipeline

import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/**
 * Immutable material-ID mappings parsed from Iris/OptiFine property files.
 *
 * Iris uses `0` when an entire entity/item property file is absent and `-1`
 * for an unmapped identifier when that file exists.
 */
data class IrisIdTable(
    val values: Map<ResourceLocation, Int> = emptyMap(),
    val missing: Int = 0,
) {
    operator fun get(identifier: ResourceLocation?): Int =
        if (identifier == null) 0 else values[identifier] ?: missing
}

data class IrisBlockIdRule(
    val id: Int,
    val identifier: ResourceLocation,
    val tag: Boolean = false,
    val properties: Map<String, String> = emptyMap(),
) {
    init {
        require(id in Short.MIN_VALUE..Short.MAX_VALUE) {
            "Iris block material ID must fit the pinned signed-short ABI: $id"
        }
    }

    fun matches(
        state: BlockState,
        tagMatcher: (ResourceLocation, BlockState) -> Boolean,
    ): Boolean {
        if (tag) {
            if (!tagMatcher(identifier, state)) return false
        } else if (state.block.identifier != identifier) {
            return false
        }
        if (properties.isEmpty()) return true
        return properties.all { (name, value) ->
            state.properties.entries.any { (property, actual) ->
                property.name == name && actual.toString().lowercase() == value
            }
        }
    }
}

data class IrisIdMaps(
    val items: IrisIdTable = IrisIdTable(),
    val entities: IrisIdTable = IrisIdTable(),
    val blocks: List<IrisBlockIdRule> = emptyList(),
) {
    // Preserve authored precedence, including tags interleaved with identifiers.
    // Meshing resolves this for every block; unrelated identifiers must not be
    // scanned on every lookup. Tag membership remains live, not cached by state.
    private val identifierRules = blocks.withIndex().filter { !it.value.tag }.groupBy { it.value.identifier }
    private val tagRules = blocks.withIndex().filter { it.value.tag }

    fun block(
        state: BlockState?,
        missing: Int,
        tagMatcher: (ResourceLocation, BlockState) -> Boolean,
    ): Int {
        if (state == null) return 0
        val direct = identifierRules[state.block.identifier]?.firstOrNull { it.value.matches(state, tagMatcher) }
        for (rule in tagRules) {
            if (direct != null && rule.index > direct.index) break
            if (rule.value.matches(state, tagMatcher)) return rule.value.id
        }
        return direct?.value?.id ?: missing
    }

    companion object {
        val EMPTY = IrisIdMaps()
    }
}
