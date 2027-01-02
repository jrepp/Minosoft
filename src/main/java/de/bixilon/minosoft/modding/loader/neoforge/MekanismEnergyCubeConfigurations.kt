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
import java.math.BigInteger
import java.math.BigDecimal
import java.util.Collections
import java.util.WeakHashMap

/** Exact source capacities/rates normalized to ten-thousandths of a Joule, including creative. */
class MekanismEnergyCubeConfigurations : AutoCloseable {
    data class Tier(val capacity: BigInteger, val output: BigInteger) {
        init {
            require(capacity.signum() > 0 && output.signum() > 0)
            require(capacity <= maximum.movePointRight(4).toBigIntegerExact() && output <= maximum.movePointRight(4).toBigIntegerExact())
        }
    }
    private val sessions = Collections.synchronizedMap(WeakHashMap<PlaySession, Map<String, Tier>>())

    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if (payload.fileName != FILE_NAME) return
        val config = decode(payload.contents)
        synchronized(sessions) {
            require(session !in sessions) { "Energy cube tiers already synchronized." }
            sessions[session] = config
        }
    }

    fun tier(session: PlaySession, name: String): Tier = requireNotNull(sessions[session]?.get(name)) {
        "Energy cube requires synchronized tier configuration."
    }

    fun capacityOrNull(session: PlaySession, name: String): BigInteger? = sessions[session]?.get(name)?.capacity

    override fun close() { sessions.clear() }

    companion object {
        const val FILE_NAME = "Mekanism/tiers.toml"
        private val maximum = BigDecimal("18446744073709551615.9999")
        private val pattern = Regex("[0-9]{1,20}(\\.[0-9]{1,4})?")
        private val mapper = TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())

        fun decode(bytes: ByteArray): Map<String, Tier> {
            require(bytes.size <= 65_536)
            val root = mapper.readTree(bytes)
            require(root != null && root.isObject)
            val cubes = root.path("tier").path("energy_cubes")
            val whole = root.path("energy_cubes") // 10.7
            fun whole(key: String): BigInteger {
                val node = whole.path(key)
                require(node.isIntegralNumber && node.bigIntegerValue().signum() > 0) { "Invalid energy cube $key" }
                return node.bigIntegerValue() * BigInteger.valueOf(10_000L)
            }
            fun quantity(key: String): BigInteger {
                val node = cubes.path(key)
                require(node.isTextual && pattern.matches(node.textValue())) { "Invalid energy cube $key" }
                val decimal = node.textValue().toBigDecimal()
                require(decimal.signum() > 0 && decimal <= maximum)
                return decimal.movePointRight(4).toBigIntegerExact()
            }
            return java.util.Map.copyOf(listOf("basic", "advanced", "elite", "ultimate", "creative").associateWith {
                if (whole.isObject) Tier(whole("${it}Capacity"), whole("${it}Output")) else Tier(quantity("${it}Storage"), quantity("${it}Output"))
            })
        }
    }
}
