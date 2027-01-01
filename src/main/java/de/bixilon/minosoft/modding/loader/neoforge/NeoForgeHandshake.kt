/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryIds
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.modding.runtime.content.RemoteRegistryMapping
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Exact-version edge protocol; the host receives validated registry contracts. */
class NeoForgeHandshake(private val catalog: RemoteRegistryCatalog, private val offer: NeoForgeNetworkOffer,
    private val acceptConfig: (PlaySession, NeoForgeConfigPayload) -> Unit = { _, _ -> }) {
    data class Snapshot(val negotiated: Boolean, val mappedStates: Int, val registries: Int, val configs: Int, val securityOwners: Int, val failure: String?)
    private data class Security(val mode: Int, val override: Boolean, val name: String)
    private class State {
        var advertised = false
        var negotiated = false
        var expected: Set<String>? = null
        val received = linkedSetOf<String>()
        val registryIds = linkedMapOf<String, Map<String,Int>>()
        var mappedStates = 0
        val configs = linkedMapOf<String, ByteArray>()
        var configBytes = 0
        var security: Map<UUID, Security> = emptyMap()
        var tiers: List<ResourceLocation> = emptyList()
        var failure: String? = null
        @Volatile var published = Snapshot(false, 0, 0, 0, 0, null)
    }

    private val states = Collections.synchronizedMap(WeakHashMap<PlaySession, State>())

    fun register(owner: String): AutoCloseable {
        val registration = ConfigurationPayloadHandlers.register(owner, ::receive)
        val closed = AtomicBoolean()
        return AutoCloseable {
            if (!closed.compareAndSet(false, true)) return@AutoCloseable
            registration.close()
            states.clear()
        }
    }

    fun snapshot(session: PlaySession): Snapshot? = synchronized(states) { states[session]?.published }

    fun snapshot(): List<Snapshot> = synchronized(states) {
        states.values.map { it.published }
    }

    private fun receive(session: PlaySession, channel: ResourceLocation, payload: ByteArray): Boolean {
        if (channel.toString() == "minecraft:register") return advertise(session, payload)
        if (channel.namespace != "neoforge" && channel.toString() != "mekanism:batch_security") return false
        val state = synchronized(states) { states.getOrPut(session) { State() } }
        // Configuration packets have one ordered session owner. Diagnostics see
        // one immutable snapshot, published after each complete packet.
        try {
            require(state.failure == null) { "NeoForge handshake previously failed." }
            when (channel.toString()) {
                "neoforge:register" -> {
                    require(!state.negotiated) { "NeoForge negotiation already completed." }
                    val query = NeoForgeNetworkCodec.decodeQuery(payload)
                    require(query.configuration.isEmpty() && query.play.isEmpty()) { "Unexpected NeoForge server query body." }
                    send(session, "neoforge:register", NeoForgeNetworkCodec.encodeQuery(offer))
                }
                "neoforge:network" -> {
                    require(!state.negotiated) { "Duplicate NeoForge network setup." }
                    val setup = NeoForgeNetworkCodec.decodeSetup(payload)
                    validateChannels(setup.configuration, offer.configuration)
                    validateChannels(setup.play, offer.play)
                    state.negotiated = true
                    log("NEOFORGE_NETWORK_NEGOTIATED configuration=${setup.configuration.size} play=${setup.play.size}")
                }
                "neoforge:frozen_registry_sync_start" -> {
                    require(state.negotiated && state.expected == null && state.mappedStates == 0) { "Out-of-order NeoForge registry start." }
                    state.expected = NeoForgeConfigurationCodec.identifiers(payload).map { it.toString() }.toSet().also { expected ->
                        require(expected.isNotEmpty() && expected.all { it in catalog.registries }) { "NeoForge server exposes registries absent from the authoritative catalog." }
                    }
                }
                "neoforge:frozen_registry" -> {
                    val registry = NeoForgeConfigurationCodec.registry(payload)
                    require(state.negotiated && registry.id in state.expected.orEmpty() && registry.id !in state.received) { "Unexpected or duplicate NeoForge registry: ${registry.id}" }
                    require(registry.aliases.isEmpty()) { "NeoForge registry alias migration is unsupported: ${registry.id}" }
                    val pinned=catalog.registries.getValue(registry.id)
                    require(registry.entries.keys==pinned.keys && registry.entries.values.toSet()==pinned.values.toSet()) { "NeoForge registry ${registry.id} differs from the pinned identity/ID sets." }
                    require(registry.id!="minecraft:block" || registry.entries==pinned) { "Changed block IDs require a new authoritative state palette." }
                    state.registryIds[registry.id]=registry.entries
                    state.received.add(registry.id)
                }
                "neoforge:frozen_registry_sync_completed" -> {
                    require(payload.isEmpty() && state.expected != null && state.received == state.expected && state.mappedStates == 0) { "Incomplete or repeated NeoForge registry synchronization." }
                    state.mappedStates = RemoteRegistryMapping.prepare(session, catalog, RemoteRegistryIds.prepare(catalog,state.registryIds)).commit()
                    send(session, "neoforge:frozen_registry_sync_completed", byteArrayOf())
                    log("NEOFORGE_REGISTRIES_MAPPED registries=${state.received.size} states=${state.mappedStates} fingerprint=${catalog.fingerprint}")
                }
                "neoforge:config_file" -> {
                    require(state.negotiated)
                    val config = NeoForgeConfigurationCodec.config(payload)
                    require(config.fileName !in state.configs && state.configs.size < 32 && config.contents.size <= 4 * 1024 * 1024 - state.configBytes) { "NeoForge configuration inventory exceeds bounds or repeats a file." }
                    acceptConfig(session, config)
                    state.configBytes += config.contents.size
                    state.configs[config.fileName] = config.contents
                }
                "neoforge:tier_sorting" -> {
                    require(state.negotiated)
                    state.tiers = NeoForgeConfigurationCodec.identifiers(payload)
                    send(session, "neoforge:tier_sorting_registry_sync_complete", byteArrayOf())
                }
                "neoforge:known_registry_data_maps" -> {
                    require(state.negotiated)
                    NeoForgeConfigurationCodec.validateOptionalDataMaps(payload)
                    send(session, "neoforge:known_registry_data_maps_reply", byteArrayOf(0))
                }
                "mekanism:batch_security" -> {
                    require(state.negotiated)
                    state.security = security(payload)
                }
                "neoforge:modded_network_setup_failed" -> error("Server rejected the pinned NeoForge channel contract; inspect the reference server negotiation log.")
                else -> return false
            }
            return true
        } catch (failure: Throwable) {
            if (state.failure == null) state.failure = failure.message?.take(1024) ?: failure.javaClass.simpleName
            throw failure
        } finally {
            state.published = Snapshot(state.negotiated, state.mappedStates, state.received.size, state.configs.size, state.security.size, state.failure)
        }
    }

    private fun advertise(session: PlaySession, payload: ByteArray): Boolean {
        require(payload.size <= 65_536) { "NeoForge channel advertisement exceeds bounds." }
        val channels = payload.toString(StandardCharsets.US_ASCII).split('\u0000')
        require(channels.size <= 4096) { "Too many NeoForge advertised channels." }
        if ("neoforge:register" !in channels) return false
        val state = synchronized(states) { states.getOrPut(session) { State() } }
        synchronized(state) {
            if (state.advertised) return true
            state.advertised = true
        }
        val advertised = listOf("minecraft:register", "minecraft:unregister", "neoforge:register", "neoforge:network", "neoforge:modded_network_setup_failed")
        send(session, "minecraft:register", advertised.joinToString("\u0000").toByteArray(StandardCharsets.US_ASCII))
        return true
    }

    private fun validateChannels(actual: Map<ResourceLocation, String?>, declared: List<NeoForgeNetworkComponent>) {
        val expected = declared.associateBy { it.id }
        require(actual.all { (id, version) -> expected[id]?.let { it.version == version } == true }) { "NeoForge negotiated an unsupported channel/version." }
        require(declared.filterNot { it.optional }.all { it.id in actual }) { "NeoForge did not negotiate all required channels." }
    }

    private fun security(bytes: ByteArray): Map<UUID, Security> = NeoForgePayloadReader(bytes).run {
        val result = linkedMapOf<UUID, Security>()
        repeat(count(4096)) {
            val id = uuid()
            val value = Security(count(2), boolean(), string(64))
            require(result.putIfAbsent(id, value) == null) { "Duplicate Mekanism security owner." }
        }
        finish()
        result
    }

    private fun send(session: PlaySession, id: String, bytes: ByteArray) {
        session.connection.send(ChannelC2SP(ResourceLocation.of(id), bytes, rawData = true))
    }

    private fun log(message: String) = Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) { message }
}
