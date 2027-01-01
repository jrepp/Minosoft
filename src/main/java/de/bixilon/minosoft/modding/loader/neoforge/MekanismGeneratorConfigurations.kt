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

    fun windAllowed(session: PlaySession): Boolean? = session.world.name?.let { name -> windDimensions[session]?.let { name.toString() !in it } }

    override fun close() { capacities.clear(); windDimensions.clear() }

    companion object {
        const val FILE_NAME = "Mekanism/generator-storage.toml"
        private val mapper = TomlMapper(TomlFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())

        fun windBlacklist(bytes: ByteArray): Set<String> {
            require(bytes.size<=65_536)
            val node=mapper.readTree(bytes)?.path("generators")?.path("wind_generator")?.path("windGenerationDimBlacklist")
            require(node!=null && node.isArray && node.size()<=256) { "Invalid synchronized wind dimension list" }
            return node.map {
                require(it.isTextual && it.textValue().length in 3..256 && it.textValue().matches("[a-z0-9_.-]+:[a-z0-9_./-]+".toRegex()))
                it.textValue()
            }.toSet()
        }

        fun advancedSolarCapacity(bytes: ByteArray): BigInteger? {
            require(bytes.size <= 65_536) { "Generator storage config exceeds 64 KiB." }
            val root = mapper.readTree(bytes)
            require(root != null && root.isObject) { "Invalid generator storage config root." }
            val node = root.path("storage").path("advancedSolarGenerator")
            if (node.isMissingNode) return null
            require(node.isTextual && node.textValue().matches("[0-9]{1,20}(\\.[0-9]{1,4})?".toRegex())) { "Invalid synchronized advanced solar capacity." }
            val capacity = node.textValue().toBigDecimal().movePointRight(4).toBigIntegerExact()
            require(capacity.signum() > 0 && capacity <= BigInteger("184467440737095516159999")) { "Advanced solar capacity is out of range." }
            return capacity
        }

        fun solarCapacity(bytes: ByteArray): Long {
            require(bytes.size <= 65_536) { "Generator storage config exceeds 64 KiB." }
            val root = mapper.readTree(bytes)
            require(root != null && root.isObject) { "Invalid generator storage config root." }
            val node = root.path("storage").path("solarGenerator")
            require(node.isTextual && node.textValue().matches("[0-9]{1,18}(\\.[0-9]{1,4})?".toRegex())) { "Invalid synchronized solar capacity." }
            val capacity = node.textValue().toBigDecimal().movePointRight(4).longValueExact()
            require(capacity > 0L) { "Solar capacity must be positive." }
            return capacity
        }
    }
}
