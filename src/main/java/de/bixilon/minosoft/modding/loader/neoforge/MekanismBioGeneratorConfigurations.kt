/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.math.BigInteger
import java.util.WeakHashMap

/** Pinned Bio Generator limits require both synchronized files; no client defaults substitute for them. */
class MekanismBioGeneratorConfigurations : AutoCloseable {
    data class Limits(val energyCapacity: BigInteger, val fuelCapacity: Long, val generation: BigInteger) {
        init {
            require(energyCapacity.signum() > 0 && energyCapacity <= MAX)
            require(fuelCapacity in 1..Int.MAX_VALUE.toLong() && generation.signum() >= 0 && generation <= MAX)
        }
    }
    private data class Settings(val tank: Long, val generation: BigInteger)
    private data class Parts(val storage: BigInteger? = null, val settings: Settings? = null)
    private val sessions = WeakHashMap<PlaySession, Parts>()

    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if (payload.fileName !in setOf(STORAGE, GENERATORS)) return
        val file = MekanismConfigFile.read(payload.contents, if (payload.fileName == STORAGE) "storage" else "generators")
        val storage = if (payload.fileName == STORAGE) file["bioGenerator"]?.let(file::energy)?.also { require(it.signum() > 0) { "Bio storage must be positive." } } else null
        val settings = if (payload.fileName == GENERATORS) file["bio_generator"]?.let { settings(file, it) } else null
        if (storage == null && settings == null) return
        synchronized(sessions) {
            val previous = sessions[session] ?: Parts()
            require(storage == null || previous.storage == null) { "Bio storage already synchronized." }
            require(settings == null || previous.settings == null) { "Bio settings already synchronized." }
            sessions[session] = Parts(storage ?: previous.storage, settings ?: previous.settings)
        }
    }

    fun limits(session: PlaySession): Limits = synchronized(sessions) {
        val parts = requireNotNull(sessions[session]) { "Bio Generator config is unavailable." }
        val settings = requireNotNull(parts.settings) { "Bio Generator settings are unavailable." }
        Limits(requireNotNull(parts.storage) { "Bio Generator storage is unavailable." }, settings.tank, settings.generation)
    }

    override fun close() { synchronized(sessions) { sessions.clear() } }

    companion object {
        const val STORAGE = "Mekanism/generator-storage.toml"
        const val GENERATORS = "Mekanism/generators.toml"
        private val MAX = MekanismConfigFile.MAX_ENERGY

        private fun settings(file: MekanismConfigFile, node: JsonNode): Settings {
            require(node.isObject)
            val tank = node.path("tankCapacity")
            require(tank.isIntegralNumber && tank.canConvertToInt() && tank.intValue() > 0)
            return Settings(tank.longValue(), file.energy(node.path("bioGeneration")))
        }
    }
}
