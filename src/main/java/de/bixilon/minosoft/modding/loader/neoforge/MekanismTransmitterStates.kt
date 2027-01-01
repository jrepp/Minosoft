/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities

/** Owned original transmitter data hosts beside the existing cable host, using common geometry/state contracts. */
object MekanismTransmitterStates {
    internal val definitions=buildMap {
        for(kind in listOf("mechanical_pipe","pressurized_tube","logistical_transporter","thermodynamic_conductor")) {
            for(tier in MekanismCableGeometry.tiers) put("${tier}_$kind",kind)
        }
        put("restrictive_transporter","logistical_transporter");put("diversion_transporter","logistical_transporter")
    }
    fun register(owner: String): AutoCloseable {
        val scope=ModRegistrationScope()
        try {
            for((name,kind) in definitions) {
                val large=kind=="mechanical_pipe" || kind=="logistical_transporter"
                val glass=name.endsWith("_logistical_transporter")
                scope.own(ContentBlockEntities.register(owner,ResourceLocation.of("mekanism:$name"),
                    if(large) MekanismTransmitterShapes.fallback else MekanismCableShapes.fallback) { session,position,state ->
                    MekanismTransmitterBlockEntity(session,position,state,large,glass,name=="diversion_transporter")
                })
            }
            return scope
        } catch(failure: Throwable) {
            try { scope.close() } catch(cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
