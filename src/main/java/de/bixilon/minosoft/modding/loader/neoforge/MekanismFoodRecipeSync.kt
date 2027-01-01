/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.recipes.ExternalRecipeContributions

/** Optional authority descriptions publish only through the shared recipe contribution service. */
class MekanismFoodRecipeSync(catalog: RemoteRegistryCatalog,
    acknowledge: (PlaySession,ByteArray)->Unit = {session,bytes -> session.connection.send(ChannelC2SP(ACK,bytes,rawData=true))}) {
    private val sync=NeoForgeSnapshotSync(catalog,CHUNK,ACK,MekanismFoodDeclarations::decode,acknowledge)
    fun declarations(session: PlaySession)=sync.snapshot(session)
    fun register(owner: String): AutoCloseable {
        val scope=ModRegistrationScope()
        try {scope.own(sync.register(owner));scope.own(ExternalRecipeContributions.registry.register(owner){session ->sync.snapshot(session)?.recipes(session) ?: emptyMap()});return scope}
        catch(failure: Throwable){try {scope.close()}catch(cleanup: Throwable){failure.addSuppressed(cleanup)};throw failure}
    }
    companion object {
        val CHUNK=ResourceLocation.of("minosoft_reference:food_recipes")
        val ACK=ResourceLocation.of("minosoft_reference:food_recipes_ack")
        fun offer(base: NeoForgeNetworkOffer)=NeoForgeSnapshotSync.offer(base,CHUNK,ACK)
    }
}
