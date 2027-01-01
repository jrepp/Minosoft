/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.item

import de.bixilon.minosoft.data.abilities.Gamemodes
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.PlaySessionStates
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Mode identities and labels are declarations. Commands never predict a replicated stack update. */
data class ItemModeChoice(val id: ResourceLocation, val label: String) {
    init { require(id.toString().length<=256 && label.length in 1..128) }
}
class ItemModeSnapshot(val title: String, val current: ResourceLocation, choices: List<ItemModeChoice>) {
    init {
        require(title.length in 1..128 && choices.size in 1..32)
        require(choices.map { it.id }.distinct().size==choices.size && choices.any { it.id==current })
    }
    val choices: List<ItemModeChoice> = java.util.List.copyOf(choices)
}
data class ItemModeContext(val session: PlaySession, val hand: Hands, val stack: ItemStack)

/** Identity-bound handle: retirement, hand replacement and disconnection invalidate all commands. */
class ItemModeHandle internal constructor(private val read: () -> ItemModeSnapshot?, private val request: (ResourceLocation)->Boolean) {
    fun snapshot() = read()
    fun select(mode: ResourceLocation) = request(mode)
}

object ItemModeControls {
    private class Callbacks(val read: (ItemModeContext)->ItemModeSnapshot?, val select: (ItemModeContext,ResourceLocation)->Boolean)
    private class Entry(val owner: String, val callbacks: QuiescentCallback<Callbacks>)
    private val publication=ContributionPublication.shared
    private val entries=publication.registry("item-mode-controls",ResourceLocation::class.java,Entry::class.java,4096) {
        IllegalArgumentException("Duplicate item mode control: $it")
    }
    fun register(owner: String, item: ResourceLocation, read: (ItemModeContext)->ItemModeSnapshot?, select: (ItemModeContext,ResourceLocation)->Boolean): AutoCloseable {
        require(owner.isNotBlank() && owner.length<=256)
        val entry=Entry(owner,QuiescentCallback(Callbacks(read,select)))
        return entries.register(item,entry,entry.callbacks::close)
    }
    private fun valid(context: ItemModeContext, entry: Entry): Boolean {
        val session=context.session
        return entries.get(context.stack.item.identifier)===entry && session.connection.active &&
            session.state==PlaySessionStates.PLAYING && session.player.gamemode!=Gamemodes.SPECTATOR &&
            session.player.items.inventory[context.hand]===context.stack
    }
    fun open(session: PlaySession, hand: Hands): ItemModeHandle? {
        val stack=session.player.items.inventory[hand] ?: return null
        val entry=entries.get(stack.item.identifier) ?: return null
        val context=ItemModeContext(session,hand,stack)
        fun snapshot(): ItemModeSnapshot? = entry.callbacks.invoke { if (valid(context,entry)) it.read(context) else null }
        if (snapshot()==null) return null
        return ItemModeHandle(::snapshot) { mode -> entry.callbacks.invoke {
            if (!valid(context,entry)) false else {
                val current=it.read(context)
                if (current==null || current.choices.none { choice -> choice.id==mode }) false else it.select(context,mode)
            }
        } ?: false }
    }
}
