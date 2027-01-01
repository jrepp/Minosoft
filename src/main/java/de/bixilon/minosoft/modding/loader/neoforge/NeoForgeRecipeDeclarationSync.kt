/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP

/** Existing IE declaration API over the shared bounded, session-bound snapshot transport. */
class NeoForgeRecipeDeclarationSync(catalog: RemoteRegistryCatalog,
    acknowledge: (PlaySession,ByteArray)->Unit = {session,bytes -> session.connection.send(ChannelC2SP(ACK,bytes,rawData=true))}) {
    private val sync=NeoForgeSnapshotSync(catalog,CHUNK,ACK,ImmersiveEngineeringServerDeclarations::decode,acknowledge)
    fun declarations(session: PlaySession)=sync.snapshot(session)
    fun register(owner: String)=sync.register(owner)
    companion object {
        const val CHUNK_BYTES=NeoForgeSnapshotSync.CHUNK_BYTES
        val CHUNK=ResourceLocation.of("minosoft_reference:recipe_declarations")
        val ACK=ResourceLocation.of("minosoft_reference:recipe_declarations_ack")
        fun offer(base: NeoForgeNetworkOffer)=NeoForgeSnapshotSync.offer(base,CHUNK,ACK)
    }
}
