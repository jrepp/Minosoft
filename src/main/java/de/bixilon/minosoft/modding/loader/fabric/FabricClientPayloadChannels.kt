/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.channels.DefaultPluginChannels
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicBoolean

class FabricClientPayloadContext internal constructor(session: PlaySession, channel: ResourceLocation, payload: ByteArray) :
    de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadContext(session, channel, payload)

fun interface FabricClientPayloadCallback {
    fun receive(context: FabricClientPayloadContext)
}

/** Source-native equivalent of Fabric's global client play networking receiver surface. */
object FabricClientPayloadChannels {
    const val MAX_PAYLOAD_BYTES = 1 shl 20

    private val capabilityProviders = FabricHookRegistry<Unit>("client-payload-channels")
    private val receivers = ClientPayloadChannels.ReceiverGroup {
        for (provider in capabilityProviders.snapshot()) {
            val started = System.nanoTime()
            FabricModDiagnostics.hookInvoked(provider.owner,"client-payload-channels",System.nanoTime()-started)
        }
    }

    fun install(owner: String): AutoCloseable = capabilityProviders.register(owner,Unit)
    fun providers(): List<String> = capabilityProviders.snapshot().map(FabricHostHook<Unit>::owner)

    private val diagnosticOwners = hashMapOf<Pair<ResourceLocation,String>,Int>()

    fun register(owner: String, channel: ResourceLocation, callback: FabricClientPayloadCallback): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256) { "Invalid Fabric payload owner." }
        val key = channel to owner
        val kind = "client-payload:$channel"
        synchronized(diagnosticOwners) {
            val count = diagnosticOwners.getOrDefault(key,0) + 1
            diagnosticOwners[key] = count
            if (count == 1) FabricModDiagnostics.hookInstalled(owner,kind)
        }
        val released = AtomicBoolean()
        fun release() {
            if (!released.compareAndSet(false,true)) return
            synchronized(diagnosticOwners) {
                val count = diagnosticOwners.getValue(key) - 1
                if (count == 0) { diagnosticOwners.remove(key);FabricModDiagnostics.hookUninstalled(owner,kind) }
                else diagnosticOwners[key] = count
            }
        }
        try {
            return receivers.register(owner,channel,{ context ->
                val started = System.nanoTime()
                try { callback.receive(FabricClientPayloadContext(context.session,context.channel,context.copyPayload())) }
                catch (error: Throwable) {
                    Log.log(LogMessageType.MOD_LOADING,LogLevels.WARN) { "FABRIC_EVENT_FAILED owner=$owner event=$kind error=${error::class.java.simpleName}: ${error.message}" }
                } finally { FabricModDiagnostics.hookInvoked(owner,kind,System.nanoTime()-started) }
            },::release)
        } catch (failure: Throwable) { release();throw failure }
    }

    /** Answers the server's channel list, so that Fabric's `canSend` there is true for [channel]. */
    fun announce(owner: String, channel: ResourceLocation): AutoCloseable = register(owner,DefaultPluginChannels.REGISTER) {
        send(it.session,DefaultPluginChannels.REGISTER,channel.toString().toByteArray(Charsets.US_ASCII))
    }

    fun registrations(): Map<ResourceLocation,List<String>> = receivers.registrations()
    fun registrations(view: ContributionPublication.View): Map<ResourceLocation,List<String>> = receivers.registrations(view)

    fun dispatch(session: PlaySession, channel: ResourceLocation, payload: ByteArray): Boolean {
        if (payload.size > MAX_PAYLOAD_BYTES) return false
        return receivers.dispatch(session,channel,payload)
    }

    fun send(session: PlaySession, channel: ResourceLocation, payload: ByteArray) {
        require(payload.size <= MAX_PAYLOAD_BYTES) {
            "Fabric payload for $channel is ${payload.size} bytes; maximum is $MAX_PAYLOAD_BYTES."
        }
        session.channels.play.sendRaw(channel, payload.copyOf())
    }
}
