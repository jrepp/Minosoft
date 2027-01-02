/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

data class NeoForgeRegistryPayload(val id: String, val entries: Map<String, Int>, val aliases: Map<String, String>) {
    /** Packets carry numbers, so an old name is never looked up. It only has to lead to an entry that exists. */
    fun requireValidAliases() {
        for ((old, name) in aliases) require(old !in entries && (name in entries || name in aliases)) { "NeoForge registry $id has an invalid alias: $old to $name" }
    }
}
data class NeoForgeConfigPayload(val fileName: String, val contents: ByteArray)

internal object NeoForgeConfigurationCodec {
    fun identifiers(bytes: ByteArray): List<ResourceLocation> = NeoForgePayloadReader(bytes).run {
        val ids = List(count(256)) { identifier() }
        require(ids.distinct().size == ids.size) { "Duplicate NeoForge configuration identifiers." }
        finish()
        ids
    }

    fun registry(bytes: ByteArray): NeoForgeRegistryPayload = NeoForgePayloadReader(bytes).run {
        val id = identifier().toString()
        val entries = linkedMapOf<String, Int>()
        val rawIds = HashSet<Int>()
        repeat(count(250_000)) {
            val raw = count(250_000)
            val name = identifier().toString()
            require(rawIds.add(raw) && entries.putIfAbsent(name, raw) == null) { "Duplicate NeoForge registry identity or ID." }
        }
        val aliases = linkedMapOf<String, String>()
        repeat(count(16_384)) {
            val alias = identifier().toString()
            val target = identifier().toString()
            require(aliases.putIfAbsent(alias, target) == null) { "Duplicate NeoForge registry alias." }
        }
        finish()
        NeoForgeRegistryPayload(id, entries, aliases)
    }

    fun config(bytes: ByteArray): NeoForgeConfigPayload = NeoForgePayloadReader(bytes).run {
        val contents = byteArray(1024 * 1024)
        val name = string(256)
        finish()
        NeoForgeConfigPayload(name, contents)
    }

    /**
     * No data-map implementation is advertised, so the server sends none. Mandatory maps fail explicitly,
     * except for those in [unused]. Returns the mandatory maps that this client goes without.
     */
    fun mandatoryDataMaps(bytes: ByteArray, unused: Set<String> = emptySet()): Set<String> = NeoForgePayloadReader(bytes).run {
        val mandatory = linkedSetOf<String>()
        val registries = HashSet<ResourceLocation>()
        var total = 0
        repeat(count(256)) {
            require(registries.add(identifier())) { "Duplicate NeoForge data-map registry." }
            val entries = count(4096 - total)
            total += entries
            val maps = HashSet<ResourceLocation>()
            repeat(entries) {
                val id = identifier()
                require(maps.add(id)) { "Duplicate NeoForge data-map identity." }
                if (!boolean()) return@repeat
                require(id.toString() in unused) { "Unsupported mandatory NeoForge data map: $id" }
                mandatory += id.toString()
            }
        }
        finish()
        mandatory
    }
}
