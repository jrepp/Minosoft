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
import java.math.BigDecimal
import java.util.Collections
import java.util.WeakHashMap

/** Source unit definition and interoperability permission are distinct; this owner executes no transfers. */
class MekanismEnergyConversionConfigurations : AutoCloseable {
    data class Settings(val joulesPerFlux: BigDecimal,val forgeEnabled: Boolean) {
        init { require(joulesPerFlux.scale() in 0..4 && joulesPerFlux>=MINIMUM && joulesPerFlux<=MAXIMUM) }
    }
    private val sessions=Collections.synchronizedMap(WeakHashMap<PlaySession,Settings>())
    fun accept(session: PlaySession,payload: NeoForgeConfigPayload) {
        if(payload.fileName!=FILE_NAME) return
        val candidate=decode(payload.contents)
        synchronized(sessions) {
            require(session !in sessions) { "Energy conversion configuration already synchronized." }
            sessions[session]=candidate
        }
    }
    fun settings(session: PlaySession): Settings = requireNotNull(sessions[session]) { "Energy conversion requires synchronized server configuration." }
    fun joulesPerFlux(session: PlaySession): BigDecimal = settings(session).joulesPerFlux
    override fun close() { sessions.clear() }

    companion object {
        const val FILE_NAME="Mekanism/general.toml"
        private val MINIMUM=BigDecimal("0.0001")
        private val MAXIMUM=BigDecimal("10000")
        private val mapper=TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())
        fun decode(bytes: ByteArray): Settings {
            require(bytes.size<=65_536) { "Energy conversion configuration exceeds 64 KiB." }
            val node=mapper.readTree(bytes)?.path("general")?.path("energy_conversion")
            require(node!=null && node.isObject) { "Missing synchronized energy conversion table." }
            val rate=node.path("feConversionRate");val disabled=node.path("blacklistForge")
            require(rate.isTextual && rate.textValue().matches(Regex("[0-9]{1,5}(\\.[0-9]{1,4})?"))) { "Invalid synchronized FE conversion rate." }
            require(disabled.isBoolean) { "Invalid synchronized FE integration permission." }
            return Settings(rate.textValue().toBigDecimal().setScale(4),!disabled.booleanValue())
        }
    }
}
