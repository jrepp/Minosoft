/*
 * Minosoft
 * Copyright (C) 2027 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.external.ExternalModDiscovery
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import java.math.BigInteger

/** What a chemical yields as fuel. 10.7 has this in a data map of the loader, 10.5 in the config. */
internal object Mekanism21Fuels {
    val MAP = ResourceLocation.of("mekanism:chemical_attribute_fuel")
    val HYDROGEN = ResourceLocation.of("mekanism:hydrogen")
    private val CHANNEL = ResourceLocation.of("neoforge:registry_data_map_sync")
    private const val MAX_FUELS = 4096
    private const val MAX_BYTES = 1024 * 1024

    /** The server sends the map after joining, and again when its data is reloaded. */
    fun register(owner: String, accept: (PlaySession, Map<ResourceLocation, BigInteger>) -> Unit): AutoCloseable = ClientPayloadChannels.register(owner, CHANNEL) { context ->
        require(context.size <= MAX_BYTES) { "NeoForge data map exceeds 1 MiB." }
        accept(context.session, decode(context.copyPayload()))
    }

    /** Energy of one mB in Joules. Only this map was asked for, so there is no other one. */
    fun decode(bytes: ByteArray): Map<ResourceLocation, BigInteger> = NeoForgePayloadReader(bytes).run {
        require(identifier() == Mekanism21.CHEMICAL && count(1) == 1 && identifier() == MAP) { "Unexpected NeoForge data map." }
        val fuels = linkedMapOf<ResourceLocation, BigInteger>()
        repeat(count(MAX_FUELS)) {
            val chemical = identifier()
            val fuel = ExternalModDiscovery.json.readTree(string(1024))
            val ticks = fuel.path("burn_time"); val energy = fuel.path("energy")
            require(ticks.canConvertToInt() && ticks.isIntegralNumber && ticks.intValue() > 0) { "Invalid burn time of $chemical." }
            require(energy.canConvertToLong() && energy.isIntegralNumber && energy.longValue() > 0L) { "Invalid fuel energy of $chemical." }
            require(fuels.put(chemical, energy.bigIntegerValue() * ticks.bigIntegerValue()) == null) { "Duplicate fuel $chemical." }
        }
        finish()
        fuels
    }
}
