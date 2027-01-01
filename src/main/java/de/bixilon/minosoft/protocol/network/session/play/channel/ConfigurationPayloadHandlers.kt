/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.network.session.play.channel

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks

/**
 * Runs in registration order on the calling packet thread, outside registry locks.
 * A handler owns its payload copy and returns true only for a consumed packet.
 * Errors propagate to the protocol owner; malformed handshakes must not fall through.
 * Closing a registration quiesces it, including invocations already in flight.
 */
class ConfigurationPayloadRegistry<T>(private val publication: ContributionPublication = ContributionPublication.shared) {
    private val registrations = PublishedCallbacks<String,(T, ResourceLocation, ByteArray) -> Boolean>(
        "configuration-payloads",String::class.java,32,publication,
    ) { IllegalArgumentException("Configuration payload owner is already registered: $it") }

    fun register(owner: String, handler: (T, ResourceLocation, ByteArray) -> Boolean): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256) { "Invalid configuration payload owner." }
        return registrations.register(owner,handler)
    }

    fun handle(context: T, channel: ResourceLocation, payload: ByteArray): Boolean = handle(context,channel,payload,publication.view())

    fun handle(context: T, channel: ResourceLocation, payload: ByteArray, view: ContributionPublication.View): Boolean {
        require(payload.size <= MAX_PAYLOAD_BYTES) { "Configuration payload exceeds $MAX_PAYLOAD_BYTES bytes." }
        for (callback in registrations.snapshot(view)) {
            if (callback.invoke { it(context,channel,payload.copyOf()) } == true) return true
        }
        return false
    }

    fun owners(): List<String> = registrations.keys()
    fun owners(view: ContributionPublication.View): List<String> = registrations.keys(view)

    companion object {
        const val MAX_PAYLOAD_BYTES = 8 * 1024 * 1024
    }
}

/** Loader-specific configuration codecs register here, never in packet dispatch. */
object ConfigurationPayloadHandlers {
    private val registry = ConfigurationPayloadRegistry<PlaySession>()

    fun register(owner: String, handler: (PlaySession, ResourceLocation, ByteArray) -> Boolean): AutoCloseable = registry.register(owner, handler)
    fun handle(session: PlaySession, channel: ResourceLocation, payload: ByteArray): Boolean = registry.handle(session, channel, payload)
    fun owners(): List<String> = registry.owners()
    fun owners(view: ContributionPublication.View): List<String> = registry.owners(view)
}
