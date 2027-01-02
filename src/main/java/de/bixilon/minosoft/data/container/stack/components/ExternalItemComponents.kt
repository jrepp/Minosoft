/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.stack.components

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.play.PacketDecoderRegistry

/**
 * Item data of mods. Components have no length on the network, so without a decoder the rest of the packet is lost.
 * A decoder reads its component to the end and returns what the client can use of it, or [Unit].
 */
object ExternalItemComponents {
    val registry = PacketDecoderRegistry<Any>()

    /** Network [id], what was sent, and what the decoder made of it */
    class Component(val id: Int, val data: ByteArray, val value: Any) {
        override fun equals(other: Any?) = other is Component && data.contentEquals(other.data)
        override fun hashCode() = data.contentHashCode()
    }

    internal val COMPONENTS = ResourceLocation.of("minecraft:data_component_type").toString()
}
