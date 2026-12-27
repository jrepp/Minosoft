/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.data.container.types

import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.minosoft.data.Trade
import de.bixilon.minosoft.data.container.InventorySynchronizedContainer
import de.bixilon.minosoft.data.container.sections.ContainerSection
import de.bixilon.minosoft.data.container.sections.HotbarSection
import de.bixilon.minosoft.data.container.sections.PassiveInventorySection
import de.bixilon.minosoft.data.container.sections.RangeSection
import de.bixilon.minosoft.data.container.slots.DefaultSlotType
import de.bixilon.minosoft.data.container.slots.RemoveOnlySlotType
import de.bixilon.minosoft.data.container.slots.SlotType
import de.bixilon.minosoft.data.registries.containers.ContainerFactory
import de.bixilon.minosoft.data.registries.containers.ContainerType
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.c2s.play.TradeC2SP

/** The screen of a villager or wandering trader. The server sends [trades] after it has opened. */
class MerchantContainer(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) :
    InventorySynchronizedContainer(session, type, title, RangeSection(MERCHANT_SLOTS, PlayerInventory.MAIN_SLOTS), id = id) {
    var trades: List<Trade>? by observed(null)

    override val sections: Array<ContainerSection> get() = SECTIONS

    override fun getSlotType(slotId: Int): SlotType? = when (slotId) {
        RESULT_SLOT -> RemoveOnlySlotType
        in 0 until MERCHANT_SLOTS + PlayerInventory.MAIN_SLOTS -> DefaultSlotType
        else -> null
    }

    /** Asks the server to move what the trade costs from the inventory into the payment slots. */
    fun select(index: Int) {
        val trades = checkNotNull(this.trades) { "The merchant has not offered anything yet" }
        require(index in trades.indices) { "There is no trade $index, only ${trades.size}" }
        session.connection.send(TradeC2SP(index))
    }

    companion object : ContainerFactory<MerchantContainer> {
        override val identifier = minecraft("merchant")
        const val RESULT_SLOT = 2
        const val MERCHANT_SLOTS = 3

        private val SECTIONS: Array<ContainerSection> = arrayOf(
            RangeSection(0, MERCHANT_SLOTS),
            HotbarSection(MERCHANT_SLOTS + PlayerInventory.PASSIVE_SLOTS),
            PassiveInventorySection(MERCHANT_SLOTS),
        )

        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): MerchantContainer {
            return MerchantContainer(session, type, title, id)
        }
    }
}
