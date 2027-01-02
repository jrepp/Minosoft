/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.electronwill.nightconfig.toml.TomlParser
import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.dataformat.toml.TomlFactory
import com.fasterxml.jackson.dataformat.toml.TomlMapper
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.util.Collections
import java.util.WeakHashMap

/** Exact synchronized capacities, owned by the activated source generation. */
class MekanismChemicalTankConfigurations : AutoCloseable {
    private val sessions = Collections.synchronizedMap(WeakHashMap<PlaySession, Map<String, Long>>())

    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if (payload.fileName != FILE_NAME) return
        val values = decode(payload.contents)
        synchronized(sessions) {
            require(session !in sessions) { "Chemical tank tiers already synchronized." }
            sessions[session] = values
        }
    }

    fun capacity(session: PlaySession, tier: String): Long = requireNotNull(sessions[session]?.get(tier)) {
        "Chemical tank contents require synchronized server tier capacity."
    }

    fun capacityOrNull(session: PlaySession, tier: String): Long? = sessions[session]?.get(tier)

    override fun close() { sessions.clear() }

    companion object {
        const val FILE_NAME = "Mekanism/tiers.toml"
        private val mapper = TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())

        fun decode(bytes: ByteArray): Map<String, Long> {
            require(bytes.size <= 65_536) { "Tier configuration exceeds 64 KiB." }
            val root = mapper.readTree(bytes)
            require(root != null && root.isObject)
            // The bounded Jackson pass validates syntax/duplicates/depth. Its pinned TOML integer
            // decoder truncates long decimal tokens, so retain the exact source parser's numbers.
            val exact = TomlParser().parse(bytes.toString(Charsets.UTF_8))
            val values = listOf("basic", "advanced", "elite", "ultimate", "creative").associateWith { tier ->
                val value = exact.get<Any>(listOf("tier","chemical_tanks","${tier}Storage")) ?: exact.get<Any>(listOf("chemical_tanks","${tier}Capacity"))
                require(value is Long || value is Int) { "Invalid $tier tank capacity." }
                (value as Number).toLong().also { require(it > 0L) { "Invalid $tier tank capacity." } }
            }
            return java.util.Map.copyOf(values)
        }
    }
}
