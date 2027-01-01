/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.container.Container
import de.bixilon.minosoft.data.container.types.UnknownContainer
import de.bixilon.minosoft.data.registries.containers.ContainerFactory
import de.bixilon.minosoft.data.registries.containers.ContainerType
import de.bixilon.minosoft.data.registries.containers.DefaultContainerFactories
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import java.util.WeakHashMap

/** Ordinary menu routes share native container/slot behavior; loader identities end at registration. */
object ContentContainerFactories {
    private class Entry(val callback: QuiescentCallback<ContainerFactory<*>>) : AutoCloseable {
        val containers = WeakHashMap<Container, Unit>()
        fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): Container? =
            callback.invoke { factory ->
                factory.build(session, type, title, slots, id).also { synchronized(containers) { containers[it] = Unit } }
            }
        override fun close() {
            callback.close()
            val live = synchronized(containers) { containers.keys.toList().also { containers.clear() } }
            var failure: Throwable? = null
            for (container in live) try {
                if (container.session.player.items.opened === container) container.session.player.items.opened = null
                container.close(force = true)
            } catch (error: Throwable) { if (failure == null) failure = error else failure.addSuppressed(error) }
            failure?.let { throw it }
        }
    }
    private val entries = ContributionPublication.shared.registry("container-factories", ResourceLocation::class.java, Entry::class.java, 4096) {
        IllegalArgumentException("Duplicate container factory: $it")
    }

    fun register(owner: String, id: ResourceLocation, factory: ContainerFactory<*>): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256)
        require(DefaultContainerFactories[id] == null) { "A content menu cannot replace a built-in container factory." }
        val entry = Entry(QuiescentCallback(factory))
        return entries.register(id, entry, entry::close)
    }

    /** Resolve at invocation time, so retained session types cannot call a retired generation. */
    fun route(id: ResourceLocation): ContainerFactory<Container> = object : ContainerFactory<Container> {
        override val identifier = id
        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): Container =
            entries.get(identifier)?.build(session, type, title, slots, id)
                ?: UnknownContainer.build(session, type, title, slots, id)
    }
}
