/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.external.ExternalModDiscovery
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/** Reads the channels that tools/neoforge-registry-export wrote on the server. */
object NeoForgeChannelReader {
    private const val MAX_BYTES = 4 * 1024 * 1024
    private const val MAX_CHANNELS = 4096

    /** Optional channels that change how other packets are sent, which this client does not implement. */
    private val UNSUPPORTED = setOf("neoforge:split")

    fun read(path: Path, release: NeoForgeRelease, sha256: String): NeoForgeNetworkOffer {
        val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_BYTES + 1) }
        require(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)) == sha256) { "NeoForge channel list hash mismatch." }
        return decode(bytes, release)
    }

    internal fun decode(bytes: ByteArray, release: NeoForgeRelease): NeoForgeNetworkOffer {
        require(bytes.size <= MAX_BYTES) { "NeoForge channel list exceeds $MAX_BYTES bytes." }
        val root = ExternalModDiscovery.json.readTree(bytes)
        require(root.path("schema").isIntegralNumber && root.path("schema").intValue() == 1) { "Unsupported NeoForge channel list schema." }
        require(root.path("minecraft").asText() == release.minecraft && root.path("loaderVersion").asText() == release.loader) { "The NeoForge channel list belongs to another server version." }
        return NeoForgeNetworkOffer(channels(root.path("configuration")), channels(root.path("play")))
    }

    private fun channels(node: JsonNode): List<NeoForgeNetworkComponent> {
        require(node.isArray && node.size() <= MAX_CHANNELS) { "Invalid NeoForge channel list." }
        return node.map { channel ->
            val version = channel.path("version")
            val optional = channel.path("optional")
            require(version.isTextual && optional.isBoolean) { "Invalid NeoForge channel: $channel" }
            val flow = channel.get("flow")?.let { NeoForgePacketFlow.valueOf(it.asText().uppercase()) }
            NeoForgeNetworkComponent(ResourceLocation.of(channel.path("id").asText()), version.textValue(), flow, optional.booleanValue())
        }.filter { component ->
            val unsupported = component.id.toString() in UNSUPPORTED
            require(!unsupported || component.optional) { "The server requires ${component.id}." }
            !unsupported
        }
    }
}
