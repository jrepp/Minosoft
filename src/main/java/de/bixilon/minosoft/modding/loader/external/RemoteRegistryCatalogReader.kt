/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.json.JsonMapper
import de.bixilon.minosoft.modding.api.content.RemoteBlockDefinition
import de.bixilon.minosoft.modding.api.content.RemoteBlockStateDefinition
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

object RemoteRegistryCatalogReader {
    const val MAX_BYTES = 32 * 1024 * 1024
    private const val MAX_ENTRIES = 250_000
    private const val MAX_STATES = 1_000_000
    private val identifier = "[a-z0-9_.-]+:[a-z0-9/._-]+".toRegex()
    private val mapper = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build().apply {
        factory.setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(16).maxStringLength(1024).maxNumberLength(10).build())
    }

    fun read(path: Path): RemoteRegistryCatalog {
        val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_BYTES + 1) }
        return decode(bytes)
    }

    internal fun decode(bytes: ByteArray): RemoteRegistryCatalog {
        require(bytes.size <= MAX_BYTES) { "Registry snapshot exceeds $MAX_BYTES bytes." }
        val root = mapper.readTree(bytes)
        require(root.path("schema").isIntegralNumber && root.path("schema").intValue() == 1) { "Unsupported registry snapshot schema." }
        val mods = root.path("mods")
        require(mods.isObject && mods.size() <= 4096) { "Invalid registry snapshot mod inventory." }
        val versions = mods.properties().associate { (id, value) ->
            require(id.length in 1..256 && value.isTextual && value.textValue().length in 1..1024) { "Invalid snapshot mod identity." }
            id to value.textValue()
        }
        val registries = root.path("registries")
        require(registries.isObject && registries.size() in 1..256) { "Invalid registry snapshot inventory." }
        var entries = 0
        val decodedRegistries = registries.properties().associate { (name, values) ->
            resource(name)
            require(values.isObject && values.size() <= MAX_ENTRIES - entries) { "Registry snapshot exceeds $MAX_ENTRIES entries." }
            entries += values.size()
            val used = HashSet<Int>()
            name to values.properties().associate { (id, value) ->
                resource(id)
                require(value.isIntegralNumber && value.canConvertToInt() && value.intValue() in 0..MAX_ENTRIES && used.add(value.intValue())) { "Invalid or duplicate registry raw ID for $id." }
                id to value.intValue()
            }
        }
        val blockIds = requireNotNull(decodedRegistries["minecraft:block"]) { "Snapshot is missing the block registry." }
        require(decodedRegistries.containsKey("minecraft:item")) { "Snapshot is missing the item registry." }
        val blocks = root.path("blocks")
        require(blocks.isArray && blocks.size() == blockIds.size && blocks.size() <= 16_384) { "Snapshot block definitions must cover the block registry." }
        val usedIds = HashSet<String>()
        val usedStates = HashSet<Int>()
        var totalStates = 0
        val decodedBlocks = blocks.map { block ->
            val id = block.text("id").also(::resource)
            require(id in blockIds && usedIds.add(id)) { "Unknown or duplicate snapshot block $id." }
            val states = block.path("states")
            require(states.isArray && states.size() in 1..65_536 && states.size() <= MAX_STATES - totalStates) { "Invalid state count for $id." }
            totalStates += states.size()
            val propertyIdentities = HashSet<Map<String, String>>()
            val default = block.path("defaultState")
            require(default.isIntegralNumber && default.canConvertToInt()) { "Missing default state for $id." }
            val decodedStates = states.map { state ->
                val rawId = state.path("networkId")
                require(rawId.isIntegralNumber && rawId.canConvertToInt() && rawId.intValue() in 0 until MAX_STATES && usedStates.add(rawId.intValue())) { "Invalid or duplicate network state ID for $id." }
                val properties = state.path("properties")
                require(properties.isObject && properties.size() <= 32) { "Invalid block properties for $id." }
                val values = properties.properties().associate { (name, value) ->
                    require(name.length in 1..64 && value.isTextual && value.textValue().length in 1..64) { "Invalid property identity for $id." }
                    name to value.textValue()
                }
                require(propertyIdentities.add(values)) { "Duplicate state properties for $id." }
                RemoteBlockStateDefinition(rawId.intValue(), values)
            }
            require(decodedStates.any { it.networkId == default.intValue() }) { "Default state does not belong to $id." }
            RemoteBlockDefinition(id, default.intValue(), decodedStates)
        }
        require((0 until totalStates).all { it in usedStates }) { "Snapshot network states must be dense from zero." }
        require(decodedBlocks.any { it.id == "minecraft:air" && it.states.any { state -> state.networkId == 0 } }) { "Snapshot network state zero must be air." }
        return RemoteRegistryCatalog(root.text("minecraft"), root.text("loader"), root.text("loaderVersion"), versions,
            decodedRegistries, decodedBlocks, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)))
    }

    private fun resource(value: String) {
        require(value.length <= 256 && identifier.matches(value)) { "Invalid snapshot resource identifier: $value" }
    }

    private fun JsonNode.text(name: String): String {
        val value = path(name)
        require(value.isTextual && value.textValue().length in 1..256) { "Invalid snapshot field $name." }
        return value.textValue()
    }
}
