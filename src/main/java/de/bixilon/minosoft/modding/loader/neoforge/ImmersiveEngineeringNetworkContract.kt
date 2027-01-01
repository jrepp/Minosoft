/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Exact 11.7.0-184 channel inventory and directions; not a declaration of gameplay support. */
object ImmersiveEngineeringNetworkContract {
    fun offer(base: NeoForgeNetworkOffer): NeoForgeNetworkOffer = base.copy(play=base.play+listOf(
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:be_sync"),null,null,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:container_update"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:speedloader_sync"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:skyhook_sync"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:minecart_shader_sync"),null,null,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:request_energy_update"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:stored_energy"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:request_rs_update"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:redstone_level"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:shader_manual"),null,null,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:birthday_party"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:magnet_equip"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:scrollwheel_item"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:obstructed_connection"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:set_ghost_slot"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:wire_sync"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:maintenance_kit"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:revolver_rotate"),null,NeoForgePacketFlow.SERVERBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:multiblock_sync"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:container_data"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:no_spam_chat"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:open_manual"),null,NeoForgePacketFlow.CLIENTBOUND,false),
        NeoForgeNetworkComponent(ResourceLocation.of("immersiveengineering:powerpack_antenna"),null,NeoForgePacketFlow.CLIENTBOUND,false)
    ))
}
