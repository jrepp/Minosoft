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

/** Exact storage and rate settings; remote multipliers already incorporate source height/sky rules. */
class MekanismWindConfigurations : AutoCloseable {
    data class Limits(val capacity: BigInteger, val baseGeneration: BigInteger, val maxOutput: BigInteger) {
        init {
            require(capacity.signum() > 0 && capacity <= MAX)
            require(baseGeneration in BigInteger.ZERO..MAX && maxOutput in BigInteger.ZERO..MAX)
        }
        fun potential(multiplier: BigInteger): BigInteger {
            require(multiplier in BigInteger.ZERO..MAX)
            return baseGeneration.multiply(multiplier).divide(BigInteger.valueOf(10_000)).min(MAX)
        }
    }
    private data class Settings(val base: BigInteger, val output: BigInteger)
    private data class Parts(val capacity: BigInteger? = null, val settings: Settings? = null)
    private val sessions = WeakHashMap<PlaySession, Parts>()

    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if (payload.fileName != STORAGE && payload.fileName != GENERATORS) return
        val root = root(payload.contents)
        val capacity = if (payload.fileName == STORAGE) root.path("storage").path("windGenerator")
            .takeUnless { it.isMissingNode }?.let(::energy)?.also { require(it.signum() > 0) } else null
        val settings = if (payload.fileName == GENERATORS) root.path("generators").path("wind_generator")
            .takeUnless { it.isMissingNode }?.let(::settings) else null
        if (capacity == null && settings == null) return
        synchronized(sessions) {
            val previous = sessions[session] ?: Parts()
            require(capacity == null || previous.capacity == null) { "Wind storage already synchronized." }
            require(settings == null || previous.settings == null) { "Wind settings already synchronized." }
            sessions[session] = Parts(capacity ?: previous.capacity, settings ?: previous.settings)
        }
    }

    fun limits(session: PlaySession): Limits = synchronized(sessions) {
        val parts = requireNotNull(sessions[session]) { "Wind Generator config is unavailable." }
        val settings = requireNotNull(parts.settings) { "Wind Generator settings are unavailable." }
        Limits(requireNotNull(parts.capacity) { "Wind Generator storage is unavailable." }, settings.base, settings.output)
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
            require(node.isTextual && pattern.matches(node.textValue())) { "Invalid synchronized wind energy value." }
            return node.textValue().toBigDecimal().movePointRight(4).toBigIntegerExact().also { require(it in BigInteger.ZERO..MAX) }
        }
        private fun settings(node: JsonNode): Settings {
            require(node.isObject)
            return Settings(energy(node.path("windGenerationMin")), energy(node.path("generationMax")).multiply(BigInteger.TWO).min(MAX))
        }
    }
}
