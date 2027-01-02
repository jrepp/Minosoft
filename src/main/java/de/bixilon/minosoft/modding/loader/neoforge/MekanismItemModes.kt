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
import de.bixilon.minosoft.modding.api.item.ItemModeContext
import de.bixilon.minosoft.modding.api.item.ItemModeControls
import de.bixilon.minosoft.modding.api.item.ItemModeSnapshot
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer

/**
 * The modes of a tool, as in the source of Mekanism 10.5 for 1.20.4. The order is the one of its enum.
 *
 * @property radial if the server takes the mode itself. Otherwise it takes how many modes to go on.
 * @property flag if it is stored as on or off and not as a number
 */
class MekanismItemModes private constructor(val item: ResourceLocation, private val title: String, private val attachment: String, private val radial: Boolean, private val flag: Boolean, vararg names: String) {
    val modes: List<ItemModeChoice> = names.map { ItemModeChoice(ResourceLocation.of("$item/${it.lowercase().replace(' ', '_')}"), it) }.let { java.util.List.copyOf(it) }
    private val channel = ResourceLocation.of(if (radial) "mekanism:radial_mode" else "mekanism:mode")

    fun read(nbt: Map<String, Any>): Int {
        val raw = nbt["neoforge:attachments"] ?: return 0
        require(raw is Map<*, *> && raw.size <= 64) { "Invalid item attachment map" }
        val value = raw[attachment] ?: return 0
        val mode = when {
            !flag && value is Int -> value
            flag && value is Byte -> if (value.toInt() == 0) 0 else 1
            flag && value is Boolean -> if (value) 1 else 0
            else -> throw IllegalArgumentException("$attachment is not a mode: $value")
        }
        return Math.floorMod(mode, modes.size)
    }

    fun encode(hand: Hands, current: Int, mode: Int): ByteArray {
        require(mode in modes.indices)
        return OutByteBuffer().apply {
            writeVarInt(if (hand == Hands.MAIN) 0 else 1) // as in EquipmentSlot
            if (radial) {
                writeVarInt(0) // not inside another mode
                writeVarInt(mode)
            } else {
                writeVarInt(Math.floorMod(mode - current, modes.size))
                writeBoolean(false) // no message, the menu shows it
            }
        }.toArray()
    }

    private fun current(context: ItemModeContext): Int? = try {
        read(Mekanism21.itemData(context.stack))
    } catch (_: IllegalArgumentException) {
        null
    }

    fun register(owner: String, ready: (PlaySession) -> Boolean): AutoCloseable {
        fun usable(session: PlaySession) = ready(session)
        return ItemModeControls.register(owner, item, read = { context ->
            val mode = if (usable(context.session)) current(context) else null
            mode?.let { ItemModeSnapshot(title, modes[it].id, modes) }
        }, select = select@{ context, selected ->
            if (!usable(context.session)) return@select false
            val current = current(context) ?: return@select false
            val mode = modes.indexOfFirst { it.id == selected }
            if (mode < 0) return@select false
            if (radial || mode != current) context.session.connection.send(ChannelC2SP(channel, encode(context.hand, current, mode), rawData = true))
            true
        })
    }

    companion object {
        val CONFIGURATOR = MekanismItemModes(ResourceLocation.of("mekanism:configurator"), "Configurator mode", "mekanism:configurator_mode", true, false, "Items", "Fluids", "Gases", "Infusion", "Pigments", "Slurries", "Energy", "Heat", "Empty", "Rotate", "Wrench")
        val CONFIGURATOR_21 = MekanismItemModes(ResourceLocation.of("mekanism:configurator"), "Configurator mode", "mekanism:configurator_mode", true, false, "Items", "Fluids", "Chemicals", "Energy", "Heat", "Empty", "Rotate", "Wrench")

        /** Servers can turn off slow, fast and vein. Then nothing changes. */
        val DISASSEMBLER = MekanismItemModes(ResourceLocation.of("mekanism:atomic_disassembler"), "Disassembler mode", "mekanism:disassembler_mode", true, false, "Normal", "Slow", "Fast", "Vein", "Off")
        val FLAMETHROWER = MekanismItemModes(ResourceLocation.of("mekanism:flamethrower"), "Flamethrower mode", "mekanism:flamethrower_mode", false, false, "Combat", "Heat", "Inferno")
        val BOW = MekanismItemModes(ResourceLocation.of("mekanism:electric_bow"), "Bow mode", "mekanism:electric_bow_mode", false, true, "Normal arrows", "Flaming arrows")
        val ALL = listOf(CONFIGURATOR, DISASSEMBLER, FLAMETHROWER, BOW)
        fun of(release: NeoForgeRelease) = if (release == NeoForgeRelease.V20_4) ALL else ALL - CONFIGURATOR + CONFIGURATOR_21
    }
}
