/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachinePortAction
import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.container.machine.MachinePortControl
import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySessionStates
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import de.bixilon.minosoft.modding.api.energy.EnergyUnits

/** One quiescent source command owner for the open menus; host screens see only typed controls. */
internal class MekanismMachineCommands(private val owns: (MachineContainer) -> Boolean,
    beginUpgrades: (MachineContainer, MekanismUpgradeDefinition) -> Boolean = { _, _ -> false },
    private val beginEjection: (MachineContainer, MekanismEjectionDefinition) -> Boolean = { _, _ -> false }) : AutoCloseable {
    private val gate = QuiescentCallback(Unit)
    private val tracking = Any()
    val policy = MekanismAccessPolicyCommands(::valid,gate)
    val frequencies = MekanismFrequencyCommands(::valid,gate)
    val itemRouting = MekanismItemRoutingCommands(::valid,gate)
    val upgrades = MekanismUpgradeCommands(::valid, beginUpgrades, tracking)
    val ports = object : MachinePortControl {
        override fun open(container: MachineContainer): Boolean = gate.invoke {
            synchronized(tracking) {
                if (portHost(container) == null) return@invoke false
                val definition = MekanismEjectionDefinition.forBlock(container.blockIdentifier ?: return@invoke false, Mekanism21.active(container.session)) ?: return@invoke false
                if (!beginEjection(container, definition)) return@invoke false
                val bytes = de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer(container.session).apply {
                    writeVarInt(2);writeVarInt(2) // Original CONTAINER_TRACK_SIDE_CONFIG interaction.
                    writeBlockPosition(requireNotNull(container.position));writeVarInt(1) // SIDE_CONFIG_WINDOW key.
                }.toArray()
                container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"),bytes,rawData = true))
                true
            }
        } ?: false

        override fun ejection(container: MachineContainer, domain: ResourceLocation): Boolean? = gate.invoke {
            if (portHost(container)?.portConfigurations()?.none { it.domain == domain } != false) return@invoke null
            container.machineState.snapshot.ejection?.enabled?.get(domain)
        }

        override fun toggleEjection(container: MachineContainer, domain: ResourceLocation): Boolean = gate.invoke {
            if (ejection(container, domain) == null) return@invoke false
            val bytes = MekanismPortControl.encodeEjection(container.session,requireNotNull(container.position),domain)
            container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:eject_configuration"),bytes,rawData = true))
            true
        } ?: false

        override fun snapshot(container: MachineContainer): MachinePortConfiguration? = gate.invoke {
            portHost(container)?.portConfiguration()
        }

        override fun configurations(container: MachineContainer): List<MachinePortConfiguration> = gate.invoke {
            portHost(container)?.portConfigurations() ?: emptyList()
        } ?: emptyList()
        override fun configure(container: MachineContainer, side: MachinePortSide, action: MachinePortAction): Boolean =
            configure(container,EnergyUnits.ELECTRICAL,side,action)
        override fun configure(container: MachineContainer, domain: ResourceLocation, side: MachinePortSide, action: MachinePortAction): Boolean = gate.invoke {
            val configuration = portHost(container)?.portConfigurations()?.singleOrNull { it.domain == domain } ?: return@invoke false
            if (side !in configuration.configurableSides) return@invoke false
            val bytes = MekanismPortControl.encode(container.session, requireNotNull(container.position), side, action, domain)
            container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:side_data"), bytes, rawData = true))
            true
        } ?: false
    }

    private fun valid(container: MachineContainer): Boolean {
        val session = container.session
        if (!session.connection.active || session.state != PlaySessionStates.PLAYING) return false
        if (session.player.items.opened !== container || session.player.items.containers[container.id] !== container) return false
        if (container.machineState.snapshot.revision == 0L || !owns(container)) return false
        val position = container.position ?: return false
        val block = session.world[position]?.block?.identifier
        if (container.blockIdentifier != null && block != container.blockIdentifier) return false
        return if (container.type.identifier == NeoForgeMachineAdapter.ENERGY_CUBE) block in NeoForgeMachineAdapter.CUBE_BLOCKS else if (container.type.identifier == NeoForgeMachineAdapter.FLUID_TANK) block in NeoForgeMachineAdapter.FLUID_TANK_BLOCKS else if (container.type.identifier == NeoForgeMachineAdapter.CHEMICAL_TANK) block in NeoForgeMachineAdapter.CHEMICAL_TANK_BLOCKS else if (container.type.identifier == MekanismFactoryDefinition.MENU) block in MekanismFactoryDefinition.DEFINITIONS else block == container.type.identifier
    }

    private fun portHost(container: MachineContainer): MekanismPortHost? {
        if (!valid(container) || (container.type.identifier != NeoForgeMachineAdapter.ENERGY_CUBE && container.blockIdentifier !in MekanismProcessorBlockEntity.BLOCKS)) return null
        val position = requireNotNull(container.position)
        return container.session.world.chunks[position.chunkPosition]?.getBlockEntity(position.inChunkPosition) as? MekanismPortHost
    }

    fun setEnergyDemand(container: MachineContainer, amount: java.math.BigInteger): Boolean = gate.invoke {
        if (!valid(container) || container.type.identifier != NeoForgeMachineAdapter.RESISTIVE_HEATER) return@invoke false
        val demand = container.machineState.snapshot.energyDemand ?: return@invoke false
        if (amount.signum() < 0 || amount > demand.maximum) return@invoke false
        val bytes = MekanismEnergyDemandControl.encode(container.session, requireNotNull(container.position), amount)
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:set_energy"), bytes, rawData = true))
        true
    } ?: false

    fun cycleConversion(container: MachineContainer): Boolean = gate.invoke {
        if(!valid(container) || container.type.identifier!=NeoForgeMachineAdapter.ROTARY || container.machineState.snapshot.conversionDirection==null)return@invoke false
        val bytes=de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer(container.session).apply {writeVarInt(2);writeVarInt(33);writeBlockPosition(requireNotNull(container.position));writeVarInt(0)}.toArray()
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"),bytes,rawData=true));true
    } ?: false

    fun cycleSecurity(container: MachineContainer, reverse: Boolean): Boolean = gate.invoke {
        if (!valid(container) || container.machineState.snapshot.security?.canConfigure(container.session.player.uuid) != true) return@invoke false
        val bytes = MekanismSecurityControl.encode(container.session, requireNotNull(container.position), reverse)
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"),bytes,rawData = true))
        true
    } ?: false

    fun cycleResourceDisposal(container: MachineContainer): Boolean = gate.invoke {
        if (!valid(container) || container.type.identifier != NeoForgeMachineAdapter.CHEMICAL_TANK || container.blockIdentifier?.path == "creative_chemical_tank" || container.machineState.snapshot.resourceDisposalMode == null) return@invoke false
        val bytes = de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer(container.session).apply {
            writeVarInt(2);writeVarInt(11) // Original GAS_MODE_BUTTON.
            writeBlockPosition(requireNotNull(container.position));writeVarInt(0)
        }.toArray()
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"),bytes,rawData = true))
        true
    } ?: false

    fun cycleRedstone(container: MachineContainer, reverse: Boolean): Boolean = gate.invoke {
        if (!valid(container) || container.machineState.snapshot.redstoneMode == null) return@invoke false
        val bytes = MekanismRedstoneControl.encode(container.session, requireNotNull(container.position), reverse)
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"), bytes, rawData = true))
        true
    } ?: false

    fun cycleContainerTransfer(container: MachineContainer, reverse: Boolean): Boolean = gate.invoke {
        if (container.type.identifier != NeoForgeMachineAdapter.FLUID_TANK || !valid(container) || container.machineState.snapshot.containerTransferMode == null) return@invoke false
        val bytes = de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer(container.session).apply {
            writeVarInt(2)
            writeVarInt(if (reverse) 34 else 33) // Original PREVIOUS_MODE / NEXT_MODE.
            writeBlockPosition(requireNotNull(container.position))
            writeVarInt(0)
        }.toArray()
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"), bytes, rawData = true))
        true
    } ?: false

    fun toggleSorting(container: MachineContainer): Boolean = gate.invoke {
        if (container.type.identifier != MekanismFactoryDefinition.MENU || !valid(container) || container.machineState.snapshot.sortingEnabled == null) return@invoke false
        val bytes = de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer(container.session).apply {
            NeoForgeRelease.requireSupported(container.session.version.name)
            writeVarInt(2) // Original INT interaction envelope.
            writeVarInt(8) // Pinned GuiInteraction.AUTO_SORT_BUTTON.
            writeBlockPosition(requireNotNull(container.position))
            writeVarInt(0)
        }.toArray()
        container.session.connection.send(ChannelC2SP(ResourceLocation.of("mekanism:gui_interact"), bytes, rawData = true))
        true
    } ?: false

    override fun close() { try { upgrades.close() } finally { gate.close() } }
}
