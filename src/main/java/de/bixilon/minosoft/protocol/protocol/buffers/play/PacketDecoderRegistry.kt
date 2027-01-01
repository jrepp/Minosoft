/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.protocol.buffers.play

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks

/** Owned optional decoders. Callbacks run outside locks; closing waits for in-flight decoding. */
class PacketDecoderRegistry<T : Any>(private val publication: ContributionPublication = ContributionPublication.shared) {
    private val registrations = PublishedCallbacks<String,(ResourceLocation, ResourceLocation?, PlayInByteBuffer) -> T?>(
        "packet-decoders",String::class.java,32,publication,
    ) { IllegalArgumentException("Packet decoder owner is already registered: $it") }

    fun register(owner: String, decoder: (ResourceLocation, PlayInByteBuffer) -> T?): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256) { "Invalid packet decoder owner." }
        return registerNamed(owner) { type,_,buffer -> decoder(type,buffer) }
    }

    /** Optional resource identity is supplied by named packet collections, without source-format state. */
    fun registerNamed(owner: String, decoder: (ResourceLocation, ResourceLocation?, PlayInByteBuffer) -> T?): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256) { "Invalid packet decoder owner." }
        return registrations.register(owner,decoder)
    }

    fun owners(): List<String> = registrations.keys()
    fun owners(view: ContributionPublication.View): List<String> = registrations.keys(view)

    /** A decoder returning null must leave the buffer untouched. */
    fun decode(type: ResourceLocation, buffer: PlayInByteBuffer): T? = decode(type,buffer,publication.view())

    fun decode(type: ResourceLocation, buffer: PlayInByteBuffer, view: ContributionPublication.View): T? {
        return decodeNamed(type,null,buffer,view)
    }

    fun decodeNamed(type: ResourceLocation, identity: ResourceLocation?, buffer: PlayInByteBuffer,
        view: ContributionPublication.View = publication.view()): T? {
        for (callback in registrations.snapshot(view)) {
            val result = callback.invoke { it(type,identity,buffer) }
            if (result != null) return result
        }
        return null
    }
}
