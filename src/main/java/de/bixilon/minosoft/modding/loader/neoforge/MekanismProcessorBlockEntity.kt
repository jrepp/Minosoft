/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.MutableJsonObject
import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.modding.api.energy.EnergyUnits

/** Replicated processor resource sides; source machines retain all simulation and routing ownership. */
class MekanismProcessorBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) :
    BlockEntity(session,position,state), MekanismPortHost {
    private val materials = MekanismMaterialPorts.definitions(state.block.identifier, Mekanism21.active(session))
    @Volatile private var ports: List<MachinePortConfiguration> = emptyList()
    override fun portConfiguration() = ports.firstOrNull { it.domain == EnergyUnits.ELECTRICAL }
    override fun portConfigurations() = ports

    @Synchronized override fun updateNBT(nbt: JsonObject) = update(if (Mekanism21.active(session)) Mekanism21.blockData(nbt) else nbt)

    private fun update(nbt: JsonObject) {
        require(nbt.size <= 64)
        if (!nbt.containsKey("componentConfig")) return
        val config = nbt["componentConfig"];require(config is Map<*, *> && config.size <= 32)
        val previous = ports
        var energy = previous.firstOrNull { it.domain == EnergyUnits.ELECTRICAL }
        var items = previous.firstOrNull { it.domain == MekanismItemPorts.DOMAIN }
        if (config.containsKey("config0")) {
            require(state.block.identifier !in NeoForgeMachineAdapter.CHEMICAL_TANK_BLOCKS && state.block.identifier != NeoForgeMachineAdapter.SOLAR_ACTIVATOR) { "This machine has no electrical port domain" }
            val sides = config["config0"];require(sides is IntArray && sides.size <= 6)
            require(sides.all { it == 0 || it == 1 }) { "Unsupported processor energy mode" }
            energy = MekanismPortControl.configuration(sides,if(state.block.identifier == NeoForgeMachineAdapter.CENTRIFUGE) MekanismItemPorts.NON_TOP_SIDES else de.bixilon.minosoft.data.container.machine.MachinePortSide.entries.toSet())
        }
        if (config.containsKey("config6")) {
            val sides = config["config6"];require(sides is IntArray)
            items = MekanismItemPorts.configuration(state.block.identifier,sides)
        }
        val candidate = arrayListOf<MachinePortConfiguration>()
        energy?.let(candidate::add);items?.let(candidate::add)
        for (definition in materials) {
            var accepted = previous.firstOrNull { it.domain == definition.domain }
            if(config.containsKey(definition.key)) {
                val sides = config[definition.key];require(sides is IntArray)
                accepted = definition.decode(sides)
            }
            accepted?.let(candidate::add)
        }
        ports = java.util.List.copyOf(if (Mekanism21.active(session)) candidate.map { Mekanism21.ports(state.block.identifier, it) } else candidate)
    }

    override fun toNbt(nbt: MutableJsonObject) {
        val config = linkedMapOf<String,IntArray>()
        for (accepted in ports) {
            if (accepted.domain == EnergyUnits.ELECTRICAL) config["config0"] = accepted.modes.map { if(it == de.bixilon.minosoft.data.container.machine.MachinePortMode.INPUT) 1 else 0 }.toIntArray()
            else if (accepted.domain == MekanismItemPorts.DOMAIN) config["config6"] = MekanismItemPorts.encode(accepted)
            else materials.firstOrNull { it.domain == accepted.domain }?.let { config[it.key] = MekanismMaterialPorts.encode(accepted) }
        }
        if(config.isNotEmpty()) nbt["componentConfig"] = config
    }

    companion object {
        val BLOCKS = java.util.Set.copyOf(NeoForgeMachineAdapter.ELECTRIC_MACHINES + NeoForgeMachineAdapter.GAS_MACHINES +
            NeoForgeMachineAdapter.CHEMICAL_TANK_BLOCKS + NeoForgeMachineAdapter.CHEMICAL_PROCESSORS + NeoForgeMachineAdapter.ORE_PROCESSORS + setOf(NeoForgeMachineAdapter.CENTRIFUGE,NeoForgeMachineAdapter.SOLAR_ACTIVATOR,NeoForgeMachineAdapter.COMBINER,NeoForgeMachineAdapter.LIQUIFIER) + NeoForgeMachineAdapter.PIGMENT_PROCESSORS + NeoForgeMachineAdapter.CONVERSION_MACHINES + NeoForgeMachineAdapter.SEPARATOR + NeoForgeMachineAdapter.SAWMILL + NeoForgeMachineAdapter.INFUSER + MekanismFactoryDefinition.DEFINITIONS.keys)
        fun register(owner: String): AutoCloseable {
            val scope = ModRegistrationScope()
            try {
                for (id in BLOCKS) scope.own(ContentBlockEntities.register(owner,id) { session,position,state -> MekanismProcessorBlockEntity(session,position,state) })
                return scope
            } catch (failure: Throwable) {
                try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }
}
