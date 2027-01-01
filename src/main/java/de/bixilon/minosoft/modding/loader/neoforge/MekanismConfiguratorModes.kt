/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.item.ItemModeChoice
import de.bixilon.minosoft.modding.api.item.ItemModeControls
import de.bixilon.minosoft.modding.api.item.ItemModeSnapshot
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer

/** Exact ConfiguratorMode attachment and root EnumRadialData ordinals from the pinned source. */
object MekanismConfiguratorModes {
    val item = ResourceLocation.of("mekanism:configurator")
    val modes = listOf("items","fluids","gases","infusion","pigments","slurries","energy","heat","empty","rotate","wrench").map {
        ItemModeChoice(ResourceLocation.of("mekanism:configurator/$it"),it.replaceFirstChar(Char::uppercase))
    }.let { java.util.List.copyOf(it) }
    fun read(nbt: Map<String,Any>): Int {
        val raw=nbt["neoforge:attachments"] ?: return 0
        require(raw is Map<*,*> && raw.size<=64) { "Invalid item attachment map" }
        val mode=raw["mekanism:configurator_mode"] ?: return 0
        require(mode is Int) { "Expected Configurator mode IntTag" }
        return Math.floorMod(mode,modes.size)
    }
    fun encode(hand: Hands, mode: Int): ByteArray {
        require(mode in modes.indices)
        return OutByteBuffer().apply {
            // EquipmentSlot MAINHAND/OFFHAND are source ordinals 0/1; root radial path is empty.
            writeVarInt(if (hand==Hands.MAIN) 0 else 1);writeVarInt(0);writeVarInt(mode)
        }.toArray()
    }
    fun register(owner: String, ready: (PlaySession)->Boolean): AutoCloseable = ItemModeControls.register(owner,item,read = { context ->
        if (context.session.version.name!="1.20.4" || !ready(context.session)) null else {
            val mode=try { read(context.stack.nbt.nbt) } catch (_: IllegalArgumentException) { return@register null }
            ItemModeSnapshot("Configurator mode",modes[mode].id,modes)
        }
    }, select = { context,selected ->
        if (context.session.version.name!="1.20.4" || !ready(context.session)) false else {
            val mode=modes.indexOfFirst { it.id==selected }
            if (mode<0) false else {
                context.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:radial_mode"),encode(context.hand,mode),rawData=true));true
            }
        }
    })
}
