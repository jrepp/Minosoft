/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installs a complete remote palette when a caller has authoritative ordered
 * state definitions. A block registry payload does not contain those
 * definitions: asset-inferred property order is not sufficient.
 */
object RemoteBlockStates {
    private const val MAX_STATES = 1_000_000
    private data class OwnedOrder(val owner: String, val states: List<Map<String, String>>)
    private val declared = linkedMapOf<ResourceLocation, OwnedOrder>()

    /** The owner must supply the source mod's actual state ordering, not asset-derived guesses. */
    @Synchronized
    fun register(owner: String, orders: Map<ResourceLocation, List<Map<String, String>>>): AutoCloseable {
        require(owner.isNotBlank() && orders.isNotEmpty()) { "State order registration must have an owner and entries." }
        require(orders.keys.all { it.namespace != "minecraft" }) { "Vanilla state order comes from the loaded version registry." }
        require(orders.values.all { it.isNotEmpty() } && orders.values.sumOf { it.size.toLong() } <= MAX_STATES) { "Invalid state order size." }
        require(orders.keys.none { it in declared }) { "A block state order is already registered." }
        val owned = orders.mapValues { (_, states) -> OwnedOrder(owner, states.map { it.toMap() }) }
        declared.putAll(owned)
        val closed = AtomicBoolean()
        return AutoCloseable {
            if (closed.compareAndSet(false, true)) synchronized(this) { owned.forEach { (id, order) -> declared.remove(id, order) } }
        }
    }

    @Synchronized
    internal fun registeredOrders(): Map<ResourceLocation, List<Map<String, String>>> = declared.mapValues { it.value.states }

    /** Prepare without mutating a session; callers can commit after validating the entire handshake. */
    internal fun prepareFromBaseline(session: PlaySession, remoteBlocks: Map<ResourceLocation, Int>, orders: Map<ResourceLocation, List<Map<String, String>>>): List<BlockState> {
        require(session.registries.blockState.flattened) { "Remote block-state palettes require a flattened registry." }
        require(!session.registries.blockState.hasNetworkStates) { "A synchronized state palette is already installed." }
        val baseline = linkedMapOf<ResourceLocation, MutableList<BlockState>>()
        var id = 0
        while (id < MAX_STATES) {
            val state = session.registries.blockState.forceGet(id) ?: break
            if (state.block.identifier.namespace == "minecraft") baseline.getOrPut(state.block.identifier) { mutableListOf() }.add(state)
            id++
        }
        require(id in 1 until MAX_STATES) { "Invalid local baseline state palette." }
        val blocks = remoteBlocks.entries.sortedBy { it.value }
        require(blocks.isNotEmpty() && blocks.indices.all { blocks[it].value == it }) { "Remote block IDs must be unique and dense." }
        val result = ArrayList<BlockState>()
        for ((identifier, _) in blocks) {
            val block = requireNotNull(session.registries.block[identifier]) { "Remote block $identifier is unavailable locally." }
            val local = block.states.toList()
            val states = if (identifier.namespace == "minecraft") {
                val original = requireNotNull(baseline[identifier]) { "No baseline state order for $identifier." }
                require(original.size == local.size && original.toSet() == local.toSet()) { "Incomplete baseline state order for $identifier." }
                original
            } else resolve(identifier, local, requireNotNull(orders[identifier]) { "No authoritative state order for $identifier." })
            require(states.isNotEmpty() && result.size.toLong() + states.size <= MAX_STATES) { "Invalid total remote state count." }
            result.addAll(states)
        }
        require(result.first().block.identifier == ResourceLocation.of("minecraft:air")) { "Remote state zero must be air." }
        return result
    }

    fun install(
        session: PlaySession,
        remoteBlocks: Map<ResourceLocation, Int>,
        orderedStates: Map<ResourceLocation, List<Map<String, String>>>,
    ): Int {
        val result = prepare(session, remoteBlocks, orderedStates)
        session.registries.blockState.installNetworkStates(result)
        return result.size
    }

    internal fun prepare(
        session: PlaySession,
        remoteBlocks: Map<ResourceLocation, Int>,
        orderedStates: Map<ResourceLocation, List<Map<String, String>>>,
    ): List<BlockState> {
        require(session.registries.blockState.flattened) { "Remote block-state palettes require a flattened registry." }
        require(remoteBlocks.isNotEmpty() && remoteBlocks.keys == orderedStates.keys) { "Ordered states must cover the entire remote block registry." }
        val blocks = remoteBlocks.entries.sortedBy { it.value }
        require(blocks.indices.all { blocks[it].value == it }) { "Remote block IDs must be unique and dense." }
        val result = ArrayList<BlockState>()
        for ((identifier, _) in blocks) {
            val block = requireNotNull(session.registries.block[identifier]) { "Remote block $identifier is unavailable locally." }
            val localStates = block.states.toList()
            val definitions = orderedStates.getValue(identifier)
            require(definitions.isNotEmpty() && definitions.size == localStates.size && result.size.toLong() + definitions.size <= MAX_STATES) {
                "Remote block $identifier has incomplete or excessive states."
            }
            result.addAll(resolve(identifier, localStates, definitions))
        }
        require(result.first().block.identifier == ResourceLocation.of("minecraft:air")) { "Remote state zero must be air." }
        return result
    }

    private fun resolve(identifier: ResourceLocation, localStates: List<BlockState>, definitions: List<Map<String, String>>): List<BlockState> {
        require(definitions.isNotEmpty() && definitions.size == localStates.size) { "Remote block $identifier has incomplete states." }
        val properties = localStates.flatMap { it.properties.keys }.associateBy { it.name }
        val byProperties = localStates.associateBy { it.properties }
        require(byProperties.size == localStates.size) { "Local block $identifier has duplicate states." }
        val used = HashSet<BlockState>()
        return definitions.map { definition ->
            val parsed = linkedMapOf<BlockProperty<*>, Any>()
            for ((name, value) in definition) {
                val property = requireNotNull(properties[name]) { "Unknown property $name for $identifier." }
                parsed[property] = requireNotNull(property.parse(value)) { "Invalid property $name for $identifier." }
            }
            val state = requireNotNull(byProperties[parsed]) { "Unknown state for $identifier: $definition" }
            require(used.add(state)) { "Duplicate ordered state for $identifier: $definition" }
            state
        }
    }
}
