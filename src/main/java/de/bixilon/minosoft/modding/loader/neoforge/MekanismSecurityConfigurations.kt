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
import java.util.WeakHashMap

/** Only synchronized source protection configuration determines the effective native access label. */
class MekanismSecurityConfigurations : AutoCloseable {
    private val sessions = WeakHashMap<PlaySession,Boolean>()
    fun accept(session: PlaySession, payload: NeoForgeConfigPayload) {
        if(payload.fileName != FILE_NAME) return
        val enabled = decode(payload.contents)
        synchronized(sessions) {
            require(session !in sessions) { "Protection setting already synchronized" }
            sessions[session] = enabled
        }
    }
    fun enabled(session: PlaySession): Boolean? = synchronized(sessions) { sessions[session] }
    override fun close() { synchronized(sessions) { sessions.clear() } }
    companion object {
        const val FILE_NAME = "Mekanism/general.toml"
        private val mapper = TomlMapper(TomlFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(1024).maxNumberLength(32).build()).build())
        fun decode(bytes: ByteArray): Boolean {
            require(bytes.size <= 65_536)
            val root = mapper.readTree(bytes)
            val value = root?.let { if (it.path("general").isObject) it.path("general") else it }?.path("security")?.path("allowProtection")
            require(value != null && value.isBoolean) { "Missing or invalid source protection setting" }
            return value.booleanValue()
        }
    }
}
