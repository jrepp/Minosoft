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
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicLong

open class ClientPayloadContext internal constructor(
    val session: PlaySession,
    val channel: ResourceLocation,
    payload: ByteArray,
) {
    private val payload = payload.copyOf()
    val size: Int get() = payload.size
    fun copyPayload(): ByteArray = payload.copyOf()
}

private typealias PayloadCallback = (ClientPayloadContext) -> Unit

/** Owned play receivers run in registration order outside locks, with independent payload copies. */
object ClientPayloadChannels {
    const val MAX_PAYLOAD_BYTES = 1 shl 20
    private data class Key(val channel: ResourceLocation, val owner: String, val id: Long, val group: ReceiverGroup?)
    private class Route(val group: ReceiverGroup?, val handlers: List<PublishedCallbacks<Key,PayloadCallback>.Handle>)
    private data class Index(val revision: Long, val channels: Map<ResourceLocation,List<Route>>)

    /** An opaque delivery group; its observer runs under the first eligible receiver's lifetime gate. */
    class ReceiverGroup(private val observed: () -> Unit = {}) {
        fun register(owner: String, channel: ResourceLocation, callback: (ClientPayloadContext) -> Unit): AutoCloseable =
            registerReceiver(owner,channel,callback,this)
        internal fun register(owner: String, channel: ResourceLocation, callback: PayloadCallback, retired: () -> Unit): AutoCloseable =
            registerReceiver(owner,channel,callback,this,retired)
        fun registrations(): Map<ResourceLocation,List<String>> = registrations(publication.view())
        fun registrations(view: ContributionPublication.View): Map<ResourceLocation,List<String>> =
            index(view).channels.mapValues { (_,routes) -> routes.filter { it.group === this }.flatMap { it.handlers }.map { it.key.owner } }.filterValues { it.isNotEmpty() }
        fun dispatch(session: PlaySession, channel: ResourceLocation, payload: ByteArray): Boolean = deliver(session,channel,payload,this)
        internal fun observe() = observed()
    }
    private val publication = ContributionPublication.shared
    private val ids = AtomicLong()
    private val callbacks = PublishedCallbacks<Key,PayloadCallback>("play-payloads",Key::class.java,4096,publication)
    private val cached = AtomicReference<Index?>()

    fun register(owner: String, channel: ResourceLocation, callback: (ClientPayloadContext) -> Unit): AutoCloseable {
        return registerReceiver(owner,channel,callback,null)
    }

    private fun registerReceiver(owner: String, channel: ResourceLocation, callback: PayloadCallback, group: ReceiverGroup?, retired: () -> Unit = {}): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256) { "Invalid client payload owner." }
        val id = ids.incrementAndGet()
        check(id > 0L) { "Client payload identities exhausted" }
        return callbacks.register(Key(channel,owner,id,group),callback) { try { retired() } finally { cached.set(null) } }
    }

    private fun index(view: ContributionPublication.View): Index {
        require(view.owner === publication) { "Contribution view belongs to another publisher" }
        val previous = cached.get()
        if (previous?.revision == view.revision) return previous
        val next = Index(view.revision,callbacks.snapshot(view).groupBy { it.key.channel }.mapValues { (_,entries) -> routes(entries) })
        cached.set(next)
        return next
    }

    private fun routes(entries: List<PublishedCallbacks<Key,PayloadCallback>.Handle>): List<Route> {
        val result = mutableListOf<Route>()
        val groups = java.util.IdentityHashMap<ReceiverGroup,MutableList<PublishedCallbacks<Key,PayloadCallback>.Handle>>()
        for (entry in entries) {
            val group = entry.key.group
            if (group == null) result += Route(null,listOf(entry))
            else {
                val handlers = groups[group] ?: mutableListOf<PublishedCallbacks<Key,PayloadCallback>.Handle>().also {
                    groups[group] = it;result += Route(group,it)
                }
                handlers += entry
            }
        }
        return result
    }

    fun registrations(): Map<ResourceLocation,List<String>> = registrations(publication.view())
    fun registrations(view: ContributionPublication.View): Map<ResourceLocation,List<String>> =
        index(view).channels.mapValues { (_,routes) -> routes.flatMap { it.handlers }.map { it.key.owner } }

    fun dispatch(session: PlaySession, channel: ResourceLocation, payload: ByteArray): Boolean = deliver(session,channel,payload,null)

    private fun deliver(session: PlaySession, channel: ResourceLocation, payload: ByteArray, selected: ReceiverGroup?): Boolean {
        require(payload.size <= MAX_PAYLOAD_BYTES) { "Client payload exceeds one MiB." }
        val routes = index(publication.view()).channels[channel] ?: return false
        var found = false
        for (route in routes) {
            if (selected != null && route.group !== selected) continue
            found = true
            var observed = false
            for (entry in route.handlers) entry.invoke {
                if (!observed) { route.group?.observe();observed = true }
                it(ClientPayloadContext(session,channel,payload))
            }
        }
        return found
    }
}
