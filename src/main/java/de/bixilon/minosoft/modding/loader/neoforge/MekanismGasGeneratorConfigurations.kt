/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.math.BigInteger
import java.util.WeakHashMap

/** Capacity is the energy of 1000 mB hydrogen, independent of the generator-storage file. 10.5 has it in the config, 10.7 in [Mekanism21Fuels]. */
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
    /** The server may send them again. */
    fun accept(session: PlaySession, fuels: Map<ResourceLocation, BigInteger>) {
        val hydrogen = requireNotNull(fuels[Mekanism21Fuels.HYDROGEN]) { "Hydrogen is no fuel on this server." }
        val capacity = capacity(hydrogen * MekanismConfigFile.QUANTA)
        synchronized(sessions) { sessions[session] = (sessions[session] ?: Parts()).copy(energy = capacity) }
    }

    fun limits(session: PlaySession): Limits = synchronized(sessions) {
        val parts = requireNotNull(sessions[session]) { "Gas generator configuration is unavailable." }
        Limits(requireNotNull(parts.energy), requireNotNull(parts.fuel))
    }
    override fun close() { synchronized(sessions) { sessions.clear() } }
    companion object {
        const val GENERAL = "Mekanism/general.toml"
        const val GENERATORS = "Mekanism/generators.toml"
        internal val MAX_ENERGY = MekanismConfigFile.MAX_ENERGY

        /** Null if it is in the data map */
        internal fun energyCapacity(bytes: ByteArray): BigInteger? {
            val file = MekanismConfigFile.read(bytes, "general")
            val density = file["energy_conversion", "HydrogenEnergyDensity"]
            if (file.whole && density == null && file["energy_conversion"] != null) return null
            return capacity(file.energy(density))
        }

        private fun capacity(density: BigInteger): BigInteger {
            require(density.signum() > 0) { "Hydrogen has no energy." }
            return density.multiply(BigInteger.valueOf(1000)).min(MAX_ENERGY)
        }

        internal fun fuelCapacity(bytes: ByteArray): Long {
            val value = MekanismConfigFile.read(bytes, "generators")["gas_generator", "tankCapacity"]
            require(value != null && value.isIntegralNumber && value.canConvertToLong()) { "Invalid gas generator tank capacity." }
            return value.longValue().also { require(it in 1L..1_000_000_000L) }
        }
    }
}
