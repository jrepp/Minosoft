/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.dataformat.toml.TomlFactory
import com.fasterxml.jackson.dataformat.toml.TomlMapper
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.util.Collections
import java.util.WeakHashMap

/** Exact synchronized capacities, owned by the activated source generation. */
class MekanismFluidTankConfigurations : AutoCloseable {
    private val sessions = Collections.synchronizedMap(WeakHashMap<PlaySession, Map<String, Int>>())

    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if (payload.fileName != FILE_NAME) return
        val values = decode(payload.contents)
        synchronized(sessions) {
            require(session !in sessions) { "Fluid tank tiers already synchronized." }
            sessions[session] = values
        }
    }

    fun capacity(session: PlaySession, tier: String): Int = requireNotNull(sessions[session]?.get(tier)) {
        "Fluid tank contents require synchronized server tier capacity."
    }

    fun capacityOrNull(session: PlaySession, tier: String): Int? = sessions[session]?.get(tier)

    override fun close() { sessions.clear() }

    companion object {
        const val FILE_NAME = "Mekanism/tiers.toml"
        private val mapper = TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())

        fun decode(bytes: ByteArray): Map<String, Int> {
            require(bytes.size <= 65_536) { "Tier configuration exceeds 64 KiB." }
            val root = mapper.readTree(bytes)
            require(root != null && root.isObject)
            val tanks = root.path("tier").path("fluid_tanks")
            val values = listOf("basic", "advanced", "elite", "ultimate", "creative").associateWith { tier ->
                val value = if (tanks.isObject) tanks.path("${tier}Storage") else root.path("fluid_tanks").path("${tier}Capacity") // 10.7
                require(value.isIntegralNumber && value.canConvertToInt() && value.intValue() > 0) { "Invalid $tier tank capacity." }
                value.intValue()
            }
            return java.util.Map.copyOf(values)
        }
    }
}
