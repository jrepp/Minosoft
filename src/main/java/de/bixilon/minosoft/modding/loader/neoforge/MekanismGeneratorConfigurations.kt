/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.tags.MinecraftTagTypes
import java.math.BigInteger
import java.util.Collections
import java.util.WeakHashMap

/** Session-owned source configuration; no fallback to guessed or client-local storage capacities. */
internal class MekanismGeneratorConfigurations : AutoCloseable {
    private data class Capacities(val solar: Long, val advancedSolar: BigInteger?)
    private val capacities = Collections.synchronizedMap(WeakHashMap<PlaySession, Capacities>())

    private val windDimensions = Collections.synchronizedMap(WeakHashMap<PlaySession, Set<String>>())

    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if(payload.fileName=="Mekanism/generators.toml") {
            val dimensions=windBlacklist(payload.contents)
            synchronized(windDimensions) { require(session !in windDimensions); windDimensions[session]=dimensions }
            return
        }
        if (payload.fileName != FILE_NAME) return
        val capacity = Capacities(solarCapacity(payload.contents), advancedSolarCapacity(payload.contents))
        synchronized(capacities) {
            require(session !in capacities) { "Generator storage config already installed." }
            capacities[session] = capacity
        }
    }

    fun solarCapacity(session: PlaySession): Long = requireNotNull(capacities[session]?.solar) {
        "Solar Generator requires synchronized server storage config."
    }

    fun advancedSolarCapacity(session: PlaySession): BigInteger = requireNotNull(capacities[session]?.advancedSolar) {
        "Advanced Solar Generator requires synchronized server storage config."
    }

    /** 10.5 lists dimensions in its config, 10.7 has a tag of their types. */
    fun windAllowed(session: PlaySession): Boolean? {
        if (Mekanism21.active(session)) {
            val type = session.registries.dimension.find { it.properties === session.world.dimension } ?: return null
            return !session.tags.isIn(MinecraftTagTypes.DIMENSION_TYPE, NO_WIND, type)
        }
        return session.world.name?.let { name -> windDimensions[session]?.let { name.toString() !in it } }
    }
    override fun close() { capacities.clear(); windDimensions.clear() }

    companion object {
        const val FILE_NAME = "Mekanism/generator-storage.toml"
        private val NO_WIND = ResourceLocation.of("c:no_wind")

        /** Empty in 10.7, see [windAllowed] */
        fun windBlacklist(bytes: ByteArray): Set<String> {
            val file = MekanismConfigFile.read(bytes, "generators")
            val node = file["wind_generator", "windGenerationDimBlacklist"]
            if (file.whole && node == null) return emptySet()
            require(node != null && node.isArray && node.size() <= 256) { "Invalid synchronized wind dimension list" }
            return node.map {
                require(it.isTextual && it.textValue().length in 3..256 && it.textValue().matches("[a-z0-9_.-]+:[a-z0-9_./-]+".toRegex()))
                it.textValue()
            }.toSet()
        }

        fun advancedSolarCapacity(bytes: ByteArray): BigInteger? {
            val file = MekanismConfigFile.read(bytes, "storage")
            return file["advancedSolarGenerator"]?.let(file::energy)?.also { require(it.signum() > 0) { "Advanced solar capacity must be positive." } }
        }

        fun solarCapacity(bytes: ByteArray): Long {
            val file = MekanismConfigFile.read(bytes, "storage")
            return file.energy(file["solarGenerator"]).longValueExact().also { require(it > 0L) { "Solar capacity must be positive." } }
        }
    }
}
