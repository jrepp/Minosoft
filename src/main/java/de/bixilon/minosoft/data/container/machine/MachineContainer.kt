/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import de.bixilon.minosoft.data.container.InventorySynchronizedContainer
import de.bixilon.minosoft.data.container.actions.types.SlotSwapContainerAction
import de.bixilon.minosoft.data.container.sections.ContainerSection
import de.bixilon.minosoft.data.container.sections.HotbarSection
import de.bixilon.minosoft.data.container.sections.PassiveInventorySection
import de.bixilon.minosoft.data.container.sections.RangeSection
import de.bixilon.minosoft.data.container.sections.SingleSlotSection
import de.bixilon.minosoft.data.container.slots.DefaultSlotType
import de.bixilon.minosoft.data.container.slots.RemoveOnlySlotType
import de.bixilon.minosoft.data.container.slots.SlotType
import de.bixilon.minosoft.data.container.types.PlayerInventory
import de.bixilon.minosoft.data.registries.containers.ContainerFactory
import de.bixilon.minosoft.data.registries.containers.ContainerType
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Source adapters supply wire slot identities; native UI owns presentation and click behavior. */
data class MachineSlot(val id: Int, val x: Int, val y: Int, val insertable: Boolean = true)

data class MachineEquipmentSlot(val id: Int, val playerSlot: Int, val x: Int, val y: Int)

data class MachineLayout(val machineSlots: Int, val visibleSlots: List<MachineSlot>, val equipmentSlots: List<MachineEquipmentSlot> = emptyList(),
    val panelWidth: Int = 176, val panelHeight: Int = 174,
    val inventoryX: Int = 8, val inventoryY: Int = 90,
    val processes: List<MachineProcessPlacement> = emptyList(),
    val playerSlots: Int = PlayerInventory.MAIN_SLOTS,
) {
    init {
        require(playerSlots==0 || playerSlots==PlayerInventory.MAIN_SLOTS)
        require(playerSlots!=0 || equipmentSlots.isEmpty())
        require(panelWidth in 176..320 && panelHeight in 174..320)
        require(inventoryX in 0..panelWidth - 160 && inventoryY in 90..panelHeight - 74)
        require(processes.size <= 16 && processes.map { it.id }.distinct().size == processes.size)
        require(processes.all { it.x in 0..panelWidth - 16 && it.y in 18..inventoryY - 20 })
        require(machineSlots in 0..64 && visibleSlots.size in 0..machineSlots)
        require(visibleSlots.map { it.id }.distinct().size == visibleSlots.size)
        require(visibleSlots.all { it.id in 0 until machineSlots && it.x in 0..panelWidth - 18 && it.y in 18..inventoryY - 20 })
        require(equipmentSlots.size <= 5 && equipmentSlots.map { it.id }.distinct().size == equipmentSlots.size)
        require(equipmentSlots.map { it.playerSlot }.distinct().size == equipmentSlots.size)
        require(equipmentSlots.all { it.id in machineSlots + 36 until machineSlots + 41 &&
            (it.playerSlot in PlayerInventory.ARMOR_OFFSET until PlayerInventory.ARMOR_OFFSET + 4 || it.playerSlot == PlayerInventory.OFFHAND_SLOT) &&
            it.x in 0..210 && it.y in 18..145 })
    }
}

class MachineContainer(
    session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int,
    val layout: MachineLayout,
    val position: BlockPosition? = null,
    private val redstoneRequest: ((MachineContainer, Boolean) -> Boolean)? = null,
    val portControl: MachinePortControl? = null,
    private val sortingRequest: ((MachineContainer) -> Boolean)? = null,
    val blockIdentifier: ResourceLocation? = null,
    val upgradeControl: MachineUpgradeControl? = null,
    private val containerTransferRequest: ((MachineContainer, Boolean) -> Boolean)? = null,
    private val resourceDisposalRequest: ((MachineContainer) -> Boolean)? = null,
    private val securityRequest: ((MachineContainer, Boolean) -> Boolean)? = null,
    val accessPolicyControl: MachineAccessPolicyControl? = null,
    private val conversionRequest: ((MachineContainer) -> Boolean)? = null,
    private val energyDemandRequest: ((MachineContainer, java.math.BigInteger) -> Boolean)? = null,
    val frequencyControl: MachineFrequencyControl? = null,
    val itemRoutingControl: MachineItemRoutingControl? = null,
    val itemCatalogControl: MachineItemCatalogControl? = null,
    val craftingControl: MachineCraftingControl? = null,
    val navigationControl: MachineNavigationControl? = null,
) : InventorySynchronizedContainer(session, type, title, RangeSection(layout.machineSlots, layout.playerSlots),inventorySlots=RangeSection(PlayerInventory.MAIN_SLOTS_START,layout.playerSlots),id=id) {
    val machineState = SynchronizedMachineScreenState(MachineScreenSnapshot(0))
    private val slotTypes = layout.visibleSlots.associate { it.id to if (it.insertable) DefaultSlotType else RemoveOnlySlotType }
    private val equipment = layout.equipmentSlots.associateBy { it.id }
    private val baseSections: Array<ContainerSection> = (layout.visibleSlots.map { SingleSlotSection(it.id) } +
        layout.equipmentSlots.map { SingleSlotSection(it.id) } +
        (if(layout.playerSlots==0)emptyList() else listOf(HotbarSection(layout.machineSlots + PlayerInventory.PASSIVE_SLOTS), PassiveInventorySection(layout.machineSlots)))).toTypedArray()

    private fun craftingSections():Array<ContainerSection> {
        val selected=craftingControl?.selected(this)
        val window=craftingControl?.windows?.singleOrNull {it.id==selected} ?: return emptyArray()
        return (window.inputs+window.output).map {SingleSlotSection(it)}.toTypedArray()
    }
    override val sections: Array<ContainerSection> get() = craftingSections() + (upgradeControl?.takeIf { machineState.snapshot.upgrades != null }?.let {
        arrayOf<ContainerSection>(SingleSlotSection(it.inputSlot), SingleSlotSection(it.outputSlot)) + baseSections
    } ?: baseSections)

    init {
        // An opening menu may receive only changed player slots. Retain the
        // already synchronized inventory until authoritative menu updates arrive.
        upgradeControl?.let {
            require(it.inputSlot in 0 until layout.machineSlots && it.outputSlot in 0 until layout.machineSlots && it.inputSlot != it.outputSlot)
            require(layout.visibleSlots.none { slot -> slot.id == it.inputSlot || slot.id == it.outputSlot })
        }
        craftingControl?.let {control ->
            require(control.windows.size in 1..16 && control.windows.map {it.id}.distinct().size==control.windows.size)
            val slots=control.windows.flatMap {it.inputs+it.output}
            require(slots.distinct().size==slots.size && slots.all {it in 0 until layout.machineSlots})
            require(layout.visibleSlots.none {it.id in slots})
        }
        val inventory = session.player.items.inventory
        repeat(layout.playerSlots) { index ->
            items[layout.machineSlots + index] = inventory.items[PlayerInventory.MAIN_SLOTS_START + index]
        }
        items::slots.observeMap(this) { changes ->
            for ((id, _) in changes.removes) equipment[id]?.let { inventory.items -= it.playerSlot }
            for ((id, stack) in changes.adds) equipment[id]?.let { inventory.items[it.playerSlot] = stack }
        }
        for (slot in layout.equipmentSlots) items[slot.id] = inventory.items[slot.playerSlot]
    }

    val canControlEnergyDemand: Boolean get() = energyDemandRequest != null
    fun setEnergyDemand(value: java.math.BigInteger): Boolean = energyDemandRequest?.invoke(this, value) ?: false

    val canControlConversion: Boolean get() = conversionRequest != null
    fun cycleConversion(): Boolean = conversionRequest?.invoke(this) ?: false

    val canControlSecurity: Boolean get() = securityRequest != null
    fun cycleSecurity(reverse: Boolean = false): Boolean = securityRequest?.invoke(this, reverse) ?: false

    val canControlResourceDisposal: Boolean get() = resourceDisposalRequest != null
    fun cycleResourceDisposal(): Boolean = resourceDisposalRequest?.invoke(this) ?: false

    val canControlRedstone: Boolean get() = redstoneRequest != null

    val canControlContainerTransfer: Boolean get() = containerTransferRequest != null

    fun cycleContainerTransfer(reverse: Boolean = false): Boolean = containerTransferRequest?.invoke(this, reverse) ?: false

    val canControlSorting: Boolean get() = sortingRequest != null

    fun toggleSorting(): Boolean = sortingRequest?.invoke(this) ?: false

    fun cycleRedstone(reverse: Boolean = false): Boolean = redstoneRequest?.invoke(this, reverse) ?: false

    override fun getSlotType(slotId: Int): SlotType? {
        craftingControl?.let {control ->
            control.windows.singleOrNull {it.id==control.selected(this)}?.let {window ->
                if(slotId==window.output)return if(machineState.snapshot.crafting?.permissions?.get(window.id)==true)RemoveOnlySlotType else null
                if(slotId in window.inputs)return DefaultSlotType
            }
        }
        if (machineState.snapshot.upgrades != null) upgradeControl?.let {
            if (slotId == it.inputSlot) return DefaultSlotType
            if (slotId == it.outputSlot) return RemoveOnlySlotType
        }
        if (slotId in layout.machineSlots until layout.machineSlots + layout.playerSlots) return DefaultSlotType
        equipment[slotId]?.let { return session.player.items.inventory.getSlotType(it.playerSlot) }
        return slotTypes[slotId]
    }

    override fun getSlotSwap(slot: SlotSwapContainerAction.SwapTargets): Int? =
        if(layout.playerSlots==0)null else if (slot == SlotSwapContainerAction.SwapTargets.OFFHAND) layout.equipmentSlots.firstOrNull { it.playerSlot == PlayerInventory.OFFHAND_SLOT }?.id else layout.machineSlots + PlayerInventory.PASSIVE_SLOTS + slot.ordinal

    companion object {
        fun type(identifier: ResourceLocation, layout: MachineLayout): ContainerType = ContainerType(identifier, object : ContainerFactory<MachineContainer> {
            override val identifier: ResourceLocation = identifier
            override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): MachineContainer =
                MachineContainer(session, type, title, id, layout)
        })
    }
}
