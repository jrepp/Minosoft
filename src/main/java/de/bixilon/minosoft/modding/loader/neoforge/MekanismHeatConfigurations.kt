/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.dataformat.toml.TomlFactory
import com.fasterxml.jackson.dataformat.toml.TomlMapper
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.math.BigInteger
import java.util.WeakHashMap

/** Pinned Heat Generator limits require both synchronized files; no client defaults substitute for them. */
class MekanismHeatConfigurations : AutoCloseable {
    data class Limits(val energyCapacity: BigInteger, val lavaCapacity: Long, val maxOutput: BigInteger) {
        init {
            require(energyCapacity.signum() > 0 && energyCapacity <= MAX)
            require(lavaCapacity in 1..Int.MAX_VALUE.toLong() && maxOutput.signum() >= 0 && maxOutput <= MAX)
        }
    }
    private data class Settings(val tank: Long, val output: BigInteger)
    private data class Parts(val storage: BigInteger? = null, val settings: Settings? = null)
    private val sessions = WeakHashMap<PlaySession, Parts>()

    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if (payload.fileName !in setOf(STORAGE, GENERATORS)) return
        val root = root(payload.contents)
        val storage = if (payload.fileName == STORAGE) root.path("storage").path("heatGenerator").takeUnless { it.isMissingNode }?.let(::energy)?.also { require(it.signum() > 0) { "Heat storage must be positive." } } else null
        val settings = if (payload.fileName == GENERATORS) root.path("generators").path("heat_generator").takeUnless { it.isMissingNode }?.let(::settings) else null
        if (storage == null && settings == null) return
        synchronized(sessions) {
            val previous = sessions[session] ?: Parts()
            require(storage == null || previous.storage == null) { "Heat storage already synchronized." }
            require(settings == null || previous.settings == null) { "Heat settings already synchronized." }
            sessions[session] = Parts(storage ?: previous.storage, settings ?: previous.settings)
        }
    }

    fun limits(session: PlaySession): Limits = synchronized(sessions) {
        val parts = requireNotNull(sessions[session]) { "Heat Generator config is unavailable." }
        val settings = requireNotNull(parts.settings) { "Heat Generator settings are unavailable." }
        Limits(requireNotNull(parts.storage) { "Heat Generator storage is unavailable." }, settings.tank, settings.output)
    }

    override fun close() { synchronized(sessions) { sessions.clear() } }

    companion object {
        const val STORAGE = "Mekanism/generator-storage.toml"
        const val GENERATORS = "Mekanism/generators.toml"
        private val MAX = BigInteger("184467440737095516159999")
        private val pattern = Regex("[0-9]{1,20}(\\.[0-9]{1,4})?")
        private val mapper = TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())
        private fun root(bytes: ByteArray): JsonNode {
            require(bytes.size <= 65_536)
            return requireNotNull(mapper.readTree(bytes)).also { require(it.isObject) }
        }
        private fun energy(node: JsonNode): BigInteger {
            require(node.isTextual && pattern.matches(node.textValue())) { "Invalid synchronized heat energy value." }
            return node.textValue().toBigDecimal().movePointRight(4).toBigIntegerExact().also { require(it.signum() >= 0 && it <= MAX) }
        }
        private fun settings(node: JsonNode): Settings {
            require(node.isObject)
            val tank = node.path("tankCapacity")
            require(tank.isIntegralNumber && tank.canConvertToInt() && tank.intValue() > 0)
            val passive = energy(node.path("heatGenerationLava")).multiply(BigInteger.valueOf(7)).min(MAX)
                .add(energy(node.path("heatGenerationNether"))).min(MAX)
            val maximum = passive.add(energy(node.path("heatGeneration"))).min(MAX).multiply(BigInteger.TWO).min(MAX)
            return Settings(tank.longValue(), maximum)
        }
    }
}
