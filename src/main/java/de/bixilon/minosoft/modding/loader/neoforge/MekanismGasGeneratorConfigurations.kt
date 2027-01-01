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
import java.util.WeakHashMap

/** Capacity is HydrogenEnergyDensity * 1000, independent of the generator-storage file. */
class MekanismGasGeneratorConfigurations : AutoCloseable {
    data class Limits(val energyCapacity: BigInteger, val fuelCapacity: Long) {
        init { require(energyCapacity in BigInteger.ONE..MAX_ENERGY && fuelCapacity in 1L..1_000_000_000L) }
    }
    private data class Parts(val energy: BigInteger? = null, val fuel: Long? = null)
    private val sessions = WeakHashMap<PlaySession, Parts>()
    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if (payload.fileName != GENERAL && payload.fileName != GENERATORS) return
        val capacity = if (payload.fileName == GENERAL) energyCapacity(payload.contents) else null
        val fuel = if (payload.fileName == GENERATORS) fuelCapacity(payload.contents) else null
        synchronized(sessions) {
            val old = sessions[session] ?: Parts()
            require(capacity == null || old.energy == null) { "Gas generator energy configuration already synchronized." }
            require(fuel == null || old.fuel == null) { "Gas generator fuel configuration already synchronized." }
            sessions[session] = Parts(capacity ?: old.energy, fuel ?: old.fuel)
        }
    }
    fun limits(session: PlaySession): Limits = synchronized(sessions) {
        val parts = requireNotNull(sessions[session]) { "Gas generator configuration is unavailable." }
        Limits(requireNotNull(parts.energy), requireNotNull(parts.fuel))
    }
    override fun close() { synchronized(sessions) { sessions.clear() } }
    companion object {
        const val GENERAL = "Mekanism/general.toml"
        const val GENERATORS = "Mekanism/generators.toml"
        internal val MAX_ENERGY = BigInteger("184467440737095516159999")
        private val mapper = TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())
        private fun root(bytes: ByteArray): com.fasterxml.jackson.databind.JsonNode {
            require(bytes.size <= 65_536)
            return requireNotNull(mapper.readTree(bytes)).also { require(it.isObject) }
        }
        internal fun energyCapacity(bytes: ByteArray): BigInteger {
            val value = root(bytes).path("general").path("energy_conversion").path("HydrogenEnergyDensity")
            require(value.isTextual && value.textValue().matches(Regex("[0-9]{1,20}(\\.[0-9]{1,4})?"))) { "Invalid hydrogen energy density." }
            val quantum = value.textValue().toBigDecimal().movePointRight(4).toBigIntegerExact()
            require(quantum in BigInteger.ONE..MAX_ENERGY)
            return quantum.multiply(BigInteger.valueOf(1000)).min(MAX_ENERGY)
        }
        internal fun fuelCapacity(bytes: ByteArray): Long {
            val value = root(bytes).path("generators").path("gas_generator").path("tankCapacity")
            require(value.isIntegralNumber && value.canConvertToLong()) { "Invalid gas generator tank capacity." }
            return value.longValue().also { require(it in 1L..1_000_000_000L) }
        }
    }
}
