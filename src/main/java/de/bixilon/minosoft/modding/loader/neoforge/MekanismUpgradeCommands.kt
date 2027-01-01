/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachineUpgradeControl
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import java.util.WeakHashMap

/** One upgrade subscription per owned menu. Source window/enum numbers never enter the native screen. */
internal class MekanismUpgradeCommands(private val valid: (MachineContainer) -> Boolean,
    private val begin: (MachineContainer, MekanismUpgradeDefinition) -> Boolean,
    private val tracking: Any = Any()) : MachineUpgradeControl, AutoCloseable {
    override val inputSlot = 0
    override val outputSlot = 1
    private val gate = QuiescentCallback(Unit)
    private val subscriptions = WeakHashMap<MachineContainer, MekanismUpgradeDefinition>()

    override fun open(container: MachineContainer): Boolean = gate.invoke {
        synchronized(tracking) {
            if (!valid(container) || container.session.version.name != "1.20.4") return@invoke false
            val definition = MekanismUpgradeDefinition.forBlock(container.blockIdentifier ?: return@invoke false) ?: return@invoke false
            synchronized(subscriptions) {
                if (subscriptions.containsKey(container) || !begin(container, definition)) return@invoke false
                subscriptions[container] = definition
            }
            // Select the original upgrade window so its virtual slots accept ordinary inventory actions.
            val selected = PlayOutByteBuffer(container.session).apply { writeByte(0); writeVarInt(8) }.toArray()
            container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:window_select"), selected, rawData = true))
            interact(container, 3, 2) // CONTAINER_TRACK_UPGRADES, UPGRADE_WINDOW.
            true
        }
    } ?: false

    override fun pending(container: MachineContainer): Boolean = gate.invoke {
        synchronized(subscriptions) { subscriptions.containsKey(container) } && container.machineState.snapshot.upgrades == null
    } ?: false

    override fun remove(container: MachineContainer, upgrade: ResourceLocation, all: Boolean): Boolean = gate.invoke {
        if (!valid(container)) return@invoke false
        val definition = synchronized(subscriptions) { subscriptions[container] } ?: return@invoke false
        val entry = definition.entries.firstOrNull { it.id == upgrade } ?: return@invoke false
        val installed = container.machineState.snapshot.upgrades?.entries?.firstOrNull { it.id == upgrade } ?: return@invoke false
        if (installed.installed == 0) return@invoke false
        interact(container, if (all) 29 else 28, entry.ordinal)
        true
    } ?: false

    private fun interact(container: MachineContainer, interaction: Int, extra: Int) {
        val bytes = PlayOutByteBuffer(container.session).apply {
            writeVarInt(2)
            writeVarInt(interaction)
            writeBlockPosition(requireNotNull(container.position))
            writeVarInt(extra)
        }.toArray()
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"), bytes, rawData = true))
    }

    override fun close() {
        gate.close()
        synchronized(subscriptions) { subscriptions.clear() }
    }
}
