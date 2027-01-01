/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.minosoft.assets.file.ZipAssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.nio.file.Path

/** Mod locales use Minecraft's common translation-key space, regardless of asset namespace. */
class ExternalModAssetsManager(path: Path, entryFilter: (String)->Boolean = { true }) : ZipAssetsManager(path.toString(),entryFilter=entryFilter) {
    override fun load(latch: AbstractLatch?) {
        super.load(latch)
        try {
            val locales = assets.entries.filter { it.key.namespace != "minecraft" && LOCALE.matches(it.key.path) }.sortedBy { it.key.toString() }
            require(locales.size <= 256 && locales.sumOf { it.value.size.toLong() } <= 32 * 1024 * 1024) { "External locale inventory exceeds its budget." }
            val additions = linkedMapOf<ResourceLocation, ByteArray>()
            for ((path, entries) in locales.groupBy { it.key.path }) {
                val canonical = ResourceLocation.of("minecraft:$path")
                val combined = assets[canonical]?.let(::language) ?: mapper.createObjectNode()
                for (entry in entries) combined.setAll<ObjectNode>(language(entry.value))
                require(combined.size() <= 65_536) { "Too many external translation keys." }
                val bytes = mapper.writeValueAsBytes(combined)
                require(bytes.size <= MAX_LOCALE_BYTES) { "Merged locale exceeds four MiB." }
                additions[canonical] = bytes
            }
            assets.putAll(additions)
        } catch (failure: Throwable) {
            unload()
            throw failure
        }
    }

    private fun language(bytes: ByteArray): ObjectNode {
        require(bytes.size <= MAX_LOCALE_BYTES) { "External locale exceeds four MiB." }
        val node = mapper.readTree(bytes)
        require(node is ObjectNode && node.size() <= 65_536) { "Invalid external locale object." }
        for ((key, value) in node.properties()) require(key.length in 1..256 && value.isTextual) { "Invalid external translation entry." }
        return node
    }

    companion object {
        private const val MAX_LOCALE_BYTES = 4 * 1024 * 1024
        private val LOCALE = "lang/[a-z0-9_]{2,32}\\.json".toRegex()
        private val mapper = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build().apply {
            factory.setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(2).maxStringLength(32_768).maxNumberLength(32).build())
        }
    }
}
