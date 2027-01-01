/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Channel identities/flows from the pinned upstream registration, not gameplay parity. */
internal object MekanismNetworkContract {
    private fun component(id: String, version: String, flow: NeoForgePacketFlow?, optional: Boolean) =
        NeoForgeNetworkComponent(ResourceLocation.of(id), version, flow, optional)

    val offer: NeoForgeNetworkOffer get() = offer(false)

    fun offer(generators: Boolean): NeoForgeNetworkOffer {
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
        for (id in listOf("advanced_add_entity", "advanced_open_screen", "auxiliary_light_data", "registry_data_map_sync", "advanced_container_set_data")) framework(id, false, true)
        configuration += component("mekanism:batch_security", "10.5.20", NeoForgePacketFlow.CLIENTBOUND, false)
        val serverbound = "add_trusted use_dropper edit_filter update_gear gui_interact item_gui_interact set_energy key mode mode_curios new_filter open_gui portable_teleport radial_mode remove_module update_module window_select entity_button item_button tile_button set_item_frequency set_tile_frequency set_frequency_color robit_name robit_skin clear_qio fill_qio qio_place qio_take qio_shift_take request_qio_data batch_configuration eject_color eject_configuration input_color side_data"
        val clientbound = "hit_block render_bolt player_data portal_fx environmental_radiation player_radiation reset_client sync_security show_mode_change update_container update_tile set_delta_movement batch_qio_sync update_qio kill_qio network_scale chemical_network fluid_network transporter_batch transporter_sync"
        for (id in serverbound.split(' ')) play += component("mekanism:$id", "10.5.20", NeoForgePacketFlow.SERVERBOUND, false)
        for (id in clientbound.split(' ')) play += component("mekanism:$id", "10.5.20", NeoForgePacketFlow.CLIENTBOUND, false)
        if (generators) for (id in listOf("gui_interact", "tile_button")) {
            play += component("mekanismgenerators:$id", "10.5.20", NeoForgePacketFlow.SERVERBOUND, false)
        }
        return NeoForgeNetworkOffer(configuration.toList(), play.toList())
    }
}
