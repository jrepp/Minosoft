/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.content

data class RemoteBlockStateDefinition(val networkId: Int, val properties: Map<String, String>)
data class RemoteBlockDefinition(val id: String, val defaultState: Int, val states: List<RemoteBlockStateDefinition>)

/** Authoritative ordered data; source loader is provenance, never a runtime branch. */
data class RemoteRegistryCatalog(
    val minecraft: String,
    val loader: String,
    val loaderVersion: String,
    val mods: Map<String, String>,
    val registries: Map<String, Map<String, Int>>,
    val blocks: List<RemoteBlockDefinition>,
    val fingerprint: String,
) {
    fun externalContent(): WorldContent {
        val blockDefinitions = blocks.filter { !it.id.startsWith("minecraft:") }.associateBy { it.id }
        val itemIds = registries.getValue("minecraft:item").keys.filter { !it.startsWith("minecraft:") }.toSet()
        val definitions = (blockDefinitions.keys + itemIds).sorted().map { id ->
            val properties = linkedMapOf<String, MutableSet<String>>()
            for (state in blockDefinitions[id]?.states.orEmpty()) {
                for ((name, value) in state.properties) properties.getOrPut(name) { linkedSetOf() }.add(value)
            }
            ContentDefinition(id, id in blockDefinitions, id in itemIds,
                properties.mapValues { it.value.toList() }, nonOpaque = true,
                defaultProperties = blockDefinitions[id]?.let { block -> block.states.first { it.networkId == block.defaultState }.properties })
        }
        return WorldContent("external", definitions, emptyList(), fingerprint)
    }
}
