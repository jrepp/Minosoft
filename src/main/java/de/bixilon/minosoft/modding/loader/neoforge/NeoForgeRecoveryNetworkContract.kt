/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Framework-only FML contract for servers hosting our recovery packs: the
 *  same neoforge 20.4 channels as the reference contract, without upstream
 *  mod channels. */
internal object NeoForgeRecoveryNetworkContract {
    private fun component(id: String, version: String, flow: NeoForgePacketFlow?, optional: Boolean) =
        NeoForgeNetworkComponent(ResourceLocation.of(id), version, flow, optional)

    fun offer(): NeoForgeNetworkOffer {
        val configuration = mutableListOf<NeoForgeNetworkComponent>()
        val play = mutableListOf<NeoForgeNetworkComponent>()
        fun framework(id: String, config: Boolean, game: Boolean, flow: NeoForgePacketFlow? = NeoForgePacketFlow.CLIENTBOUND) {
            val entry = component("neoforge:$id", "20.4", flow, true)
            if (config) configuration += entry
            if (game) play += entry
        }
        framework("tier_sorting", true, true)
        framework("config_file", true, true)
        framework("frozen_registry_sync_start", true, false)
        framework("frozen_registry", true, false)
        framework("frozen_registry_sync_completed", true, false, null)
        framework("tier_sorting_registry_sync_complete", true, false, NeoForgePacketFlow.SERVERBOUND)
        framework("known_registry_data_maps", true, false)
        framework("known_registry_data_maps_reply", true, false, NeoForgePacketFlow.SERVERBOUND)
        for (id in listOf("advanced_add_entity", "advanced_open_screen", "auxiliary_light_data",
            "registry_data_map_sync", "advanced_container_set_data")) framework(id, false, true)
        return NeoForgeNetworkOffer(configuration, play)
    }
}
