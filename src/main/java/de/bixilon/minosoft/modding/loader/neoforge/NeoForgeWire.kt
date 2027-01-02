/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import java.util.UUID

private const val MAX_SECURITY_OWNERS = 4096

/** An answer to one configuration payload. */
class NeoForgeReply(val channel: String, val payload: ByteArray = byteArrayOf())

/** How one player shares their Mekanism machines. */
data class MekanismSecurity(val mode: Int, val override: Boolean, val name: String)

/** What differs between loader versions. The order of the handshake is shared and lives in [NeoForgeHandshake]. */
interface NeoForgeWire {
    /** Data maps that a checked mod calls mandatory, but that only describe things this client does not show yet. */
    val unusedDataMaps: Set<String> get() = emptySet()

    fun decodeQuery(bytes: ByteArray): NeoForgeNetworkOffer
    fun encodeQuery(offer: NeoForgeNetworkOffer): ByteArray
    fun decodeSetup(bytes: ByteArray): NeoForgeNetworkSetup
    fun decodeConfig(bytes: ByteArray): NeoForgeConfigPayload

    /** Mekanism sends this during configuration, in a layout that changed with its version for 1.21. */
    fun decodeSecurity(bytes: ByteArray): Map<UUID, MekanismSecurity>

    /** Steps that only this version has; null if the channel is none of them. */
    fun step(channel: String, payload: ByteArray): NeoForgeReply?
}

/** NeoForge 20.4 */
object NeoForge20Wire : NeoForgeWire {
    override fun decodeQuery(bytes: ByteArray) = NeoForgeNetworkCodec.decodeQuery(bytes)
    override fun encodeQuery(offer: NeoForgeNetworkOffer) = NeoForgeNetworkCodec.encodeQuery(offer)
    override fun decodeSetup(bytes: ByteArray) = NeoForgeNetworkCodec.decodeSetup(bytes)
    override fun decodeConfig(bytes: ByteArray) = NeoForgeConfigurationCodec.config(bytes)

    override fun decodeSecurity(bytes: ByteArray): Map<UUID, MekanismSecurity> = NeoForgePayloadReader(bytes).run {
        val result = linkedMapOf<UUID, MekanismSecurity>()
        repeat(count(MAX_SECURITY_OWNERS)) {
            require(result.putIfAbsent(uuid(), MekanismSecurity(count(2), boolean(), string(64))) == null) { "Duplicate Mekanism security owner." }
        }
        finish()
        result
    }

    override fun step(channel: String, payload: ByteArray): NeoForgeReply? {
        if (channel != "neoforge:tier_sorting") return null
        NeoForgeConfigurationCodec.identifiers(payload)
        return NeoForgeReply("neoforge:tier_sorting_registry_sync_complete")
    }
}

/**
 * NeoForge 21.1: channels are grouped by protocol phase and always have a version.
 * Extended enums and feature flags are compared before the game starts.
 */
object NeoForge21Wire : NeoForgeWire {
    // Ordinals of ConnectionProtocol
    private const val PLAY = 1
    private const val CONFIGURATION = 4
    private const val MAX_CHANNELS = 4096
    private const val MAX_ENUMS = 1024
    override val unusedDataMaps = setOf("cooled_coolant", "heated_coolant", "fuel", "radioactivity").mapTo(hashSetOf("mekanism:chemical_solid_tag")) { "mekanism:chemical_attribute_$it" }
    private val CHECKS = setOf("SERVERBOUND", "CLIENTBOUND", "BIDIRECTIONAL")

    override fun decodeQuery(bytes: ByteArray): NeoForgeNetworkOffer {
        val phases = phases(bytes) { reader ->
            val id = reader.identifier()
            val version = reader.string(1024)
            val flow = if (reader.boolean()) NeoForgePacketFlow.entries[reader.count(1)] else null
            NeoForgeNetworkComponent(id, version, flow, reader.boolean())
        }
        for (components in phases.values) require(components.distinctBy { it.id }.size == components.size) { "Duplicate NeoForge channel." }
        return NeoForgeNetworkOffer(phases[CONFIGURATION].orEmpty(), phases[PLAY].orEmpty())
    }

    override fun encodeQuery(offer: NeoForgeNetworkOffer): ByteArray {
        require(offer.configuration.size.toLong() + offer.play.size <= MAX_CHANNELS) { "Too many NeoForge channels." }
        return OutByteBuffer().apply {
            writeVarInt(2)
            for ((phase, components) in listOf(CONFIGURATION to offer.configuration, PLAY to offer.play)) {
                require(components.distinctBy { it.id }.size == components.size) { "Duplicate NeoForge channels." }
                writeVarInt(phase)
                writeVarInt(components.size)
                for (component in components) {
                    writeResourceLocation(component.id)
                    writeString(requireNotNull(component.version) { "NeoForge channel ${component.id} has no version." })
                    writeBoolean(component.flow != null)
                    component.flow?.let { writeVarInt(it.ordinal) }
                    writeBoolean(component.optional)
                }
            }
        }.toArray().also { require(it.size <= NeoForgeNetworkCodec.MAX_PAYLOAD_BYTES) }
    }

    override fun decodeSetup(bytes: ByteArray): NeoForgeNetworkSetup {
        val phases = phases(bytes) { reader ->
            val key = reader.identifier()
            require(reader.identifier() == key) { "NeoForge channel $key is listed under another name." }
            key to reader.string(1024)
        }
        fun channels(phase: Int): Map<ResourceLocation, String?> {
            val channels = phases[phase].orEmpty()
            return channels.toMap().also { require(it.size == channels.size) { "Duplicate NeoForge negotiated channel." } }
        }
        return NeoForgeNetworkSetup(channels(CONFIGURATION), channels(PLAY))
    }

    override fun decodeConfig(bytes: ByteArray): NeoForgeConfigPayload = NeoForgePayloadReader(bytes).run {
        val name = string(256)
        val contents = byteArray(1024 * 1024)
        finish()
        NeoForgeConfigPayload(name, contents)
    }

    /** Settings and names of Mekanism 10.7 are two separate maps. */
    override fun decodeSecurity(bytes: ByteArray): Map<UUID, MekanismSecurity> = NeoForgePayloadReader(bytes).run {
        val settings = linkedMapOf<UUID, Pair<Int, Boolean>>()
        repeat(count(MAX_SECURITY_OWNERS)) {
            require(settings.putIfAbsent(uuid(), count(2) to boolean()) == null) { "Duplicate Mekanism security owner." }
        }
        val names = HashMap<UUID, String>()
        repeat(count(MAX_SECURITY_OWNERS)) { require(names.putIfAbsent(uuid(), string(64)) == null) { "Duplicate Mekanism security name." } }
        finish()
        settings.mapValues { (owner, setting) -> MekanismSecurity(setting.first, setting.second, names[owner].orEmpty()) }
    }

    override fun step(channel: String, payload: ByteArray): NeoForgeReply? = when (channel) {
        "neoforge:extensible_enum_data" -> {
            val extended = extendedEnums(payload)
            require(extended.isEmpty()) { "The server extends enums that this client does not know: $extended" }
            NeoForgeReply("neoforge:extensible_enum_ack")
        }
        "neoforge:feature_flags" -> {
            val flags = NeoForgeConfigurationCodec.identifiers(payload)
            require(flags.isEmpty()) { "The server uses feature flags that this client does not know: $flags" }
            NeoForgeReply("neoforge:feature_flags_ack")
        }
        else -> null
    }

    /** The added values of every enum that a mod extended. */
    internal fun extendedEnums(bytes: ByteArray): Map<String, List<String>> = NeoForgePayloadReader(bytes).run {
        val names = HashSet<String>()
        val extended = linkedMapOf<String, List<String>>()
        repeat(count(MAX_ENUMS)) {
            val name = string(1024)
            require(names.add(name)) { "Duplicate NeoForge enum $name." }
            val check = string(32)
            require(check in CHECKS) { "Unknown NeoForge enum check $check." }
            if (!boolean()) return@repeat
            val vanilla = count(65_536)
            val total = count(65_536)
            val added = List(count(4096)) { string(1024) }
            require(total - vanilla == added.size) { "NeoForge enum $name does not list all of its added values." }
            extended[name] = added
        }
        finish()
        extended
    }

    private fun <T> phases(bytes: ByteArray, read: (NeoForgePayloadReader) -> T): Map<Int, List<T>> = NeoForgePayloadReader(bytes).run {
        val phases = linkedMapOf<Int, List<T>>()
        var remaining = MAX_CHANNELS
        repeat(count(2)) {
            val phase = count(CONFIGURATION)
            require(phase == PLAY || phase == CONFIGURATION) { "NeoForge lists channels for protocol phase $phase." }
            val channels = List(count(remaining)) { read(this) }
            remaining -= channels.size
            require(phases.put(phase, channels) == null) { "Duplicate NeoForge protocol phase." }
        }
        finish()
        phases
    }
}
