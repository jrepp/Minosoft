/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

enum class NeoForgePacketFlow { SERVERBOUND, CLIENTBOUND }

data class NeoForgeNetworkComponent(
    val id: ResourceLocation,
    val version: String?,
    val flow: NeoForgePacketFlow?,
    val optional: Boolean,
)

data class NeoForgeNetworkOffer(
    val configuration: List<NeoForgeNetworkComponent>,
    val play: List<NeoForgeNetworkComponent>,
)

data class NeoForgeNetworkSetup(
    val configuration: Map<ResourceLocation, String?>,
    val play: Map<ResourceLocation, String?>,
)

/** Exact 20.4.253 configuration wire schema; never instantiate upstream types. */
object NeoForgeNetworkCodec {
    const val MAX_PAYLOAD_BYTES = 8 * 1024 * 1024
    private const val MAX_COMPONENTS = 4096

    fun decodeQuery(bytes: ByteArray): NeoForgeNetworkOffer {
        val reader = NeoForgePayloadReader(bytes)
        val configuration = reader.components(MAX_COMPONENTS)
        val play = reader.components(MAX_COMPONENTS - configuration.size)
        reader.finish()
        return NeoForgeNetworkOffer(configuration, play)
    }

    fun encodeQuery(offer: NeoForgeNetworkOffer): ByteArray {
        require(offer.configuration.size.toLong() + offer.play.size <= MAX_COMPONENTS) { "Too many NeoForge channels." }
        fun validate(components: List<NeoForgeNetworkComponent>) {
            require(components.map { it.id }.distinct().size == components.size) { "Duplicate NeoForge channels." }
            for (component in components) {
                require(component.id.namespace.length <= 256 && component.id.path.length <= 256 &&
                    component.id.namespace.length + component.id.path.length <= 255) { "NeoForge channel identifier is too long." }
                require(component.version == null || component.version.length <= 1024 &&
                    component.version.toByteArray(StandardCharsets.UTF_8).size <= 1024) { "NeoForge channel version is too long." }
            }
        }
        validate(offer.configuration)
        validate(offer.play)
        return OutByteBuffer().apply {
            for (components in listOf(offer.configuration, offer.play)) {
                writeVarInt(components.size)
                for (component in components) {
                    writeResourceLocation(component.id)
                    writeBoolean(component.version != null)
                    component.version?.let(::writeString)
                    writeBoolean(component.flow != null)
                    component.flow?.let { writeVarInt(it.ordinal) }
                    writeBoolean(component.optional)
                }
            }
        }.toArray().also { require(it.size <= MAX_PAYLOAD_BYTES) }
    }

    fun decodeSetup(bytes: ByteArray): NeoForgeNetworkSetup {
        val reader = NeoForgePayloadReader(bytes)
        fun channels(limit: Int): Map<ResourceLocation, String?> {
            val result = linkedMapOf<ResourceLocation, String?>()
            repeat(reader.count(limit)) {
                val id = reader.identifier()
                require(id !in result) { "Duplicate NeoForge negotiated channel: $id" }
                result[id] = if (reader.boolean()) reader.string(1024) else null
            }
            return result
        }
        val configuration = channels(MAX_COMPONENTS)
        val play = channels(MAX_COMPONENTS - configuration.size)
        reader.finish()
        return NeoForgeNetworkSetup(configuration, play)
    }

    private fun NeoForgePayloadReader.components(limit: Int): List<NeoForgeNetworkComponent> {
        val result = ArrayList<NeoForgeNetworkComponent>()
        val used = HashSet<ResourceLocation>()
        repeat(count(limit)) {
            val id = identifier()
            require(used.add(id)) { "Duplicate NeoForge channel: $id" }
            val version = if (boolean()) string(1024) else null
            val flow = if (boolean()) NeoForgePacketFlow.entries[count(1)] else null
            result += NeoForgeNetworkComponent(id, version, flow, boolean())
        }
        return result
    }
}

/** Bounded primitives shared by this loader's configuration payload codecs. */
internal class NeoForgePayloadReader(private val bytes: ByteArray) {
    private var offset = 0

    init {
        require(bytes.size <= NeoForgeNetworkCodec.MAX_PAYLOAD_BYTES) { "NeoForge configuration payload is too large." }
    }

    fun count(maximum: Int): Int {
        require(maximum >= 0)
        var value = 0
        repeat(5) { index ->
            val byte = byte()
            require(index < 4 || byte and 0xF8 == 0) { "NeoForge VarInt overflows a nonnegative integer." }
            value = value or ((byte and 0x7F) shl (index * 7))
            if (byte and 0x80 == 0) {
                require(value <= maximum) { "NeoForge count $value exceeds $maximum." }
                return value
            }
        }
        throw IllegalArgumentException("NeoForge VarInt exceeds five bytes.")
    }

    private fun byte(): Int {
        require(offset < bytes.size) { "Truncated NeoForge payload." }
        return bytes[offset++].toInt() and 0xFF
    }

    fun byteArray(maximumBytes: Int): ByteArray {
        val length = count(maximumBytes)
        require(length <= bytes.size - offset) { "Truncated NeoForge byte array." }
        return bytes.copyOfRange(offset, offset + length).also { offset += length }
    }

    fun uuid(): java.util.UUID {
        require(bytes.size - offset >= 16) { "Truncated NeoForge UUID." }
        val buffer = ByteBuffer.wrap(bytes, offset, 16)
        return java.util.UUID(buffer.long, buffer.long).also { offset += 16 }
    }

    fun boolean(): Boolean = when (byte()) {
        0 -> false
        1 -> true
        else -> throw IllegalArgumentException("Invalid NeoForge boolean.")
    }

    fun string(maximumBytes: Int): String {
        val length = count(maximumBytes)
        require(length <= bytes.size - offset) { "Truncated NeoForge string." }
        val decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val value = decoder.decode(ByteBuffer.wrap(bytes, offset, length)).toString()
        offset += length
        return value
    }

    fun identifier(): ResourceLocation {
        val value = string(256)
        require(IDENTIFIER.matches(value)) { "Invalid NeoForge resource identifier: $value" }
        return ResourceLocation.of(value)
    }

    fun finish() {
        require(offset == bytes.size) { "Trailing bytes in NeoForge configuration payload." }
    }

    companion object {
        private val IDENTIFIER = "[a-z0-9_.-]+:[a-z0-9/._-]+".toRegex()
    }
}
