/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.containers.ContainerType
import de.bixilon.minosoft.data.registries.containers.DefaultContainerFactories
import de.bixilon.minosoft.data.entities.block.BlockEntityFactory
import de.bixilon.minosoft.data.registries.blocks.entites.BlockEntityType
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.types.Block
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.modding.api.content.RemoteRegistryIds
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Prepared on the join owner before publication of a playing session. All ID
 * and property validation completes before mutating its unpublished registries.
 * This is not an in-place registry reload/migration API for an active world.
 */
class RemoteRegistryMapping private constructor(
    private val session: PlaySession,
    private val ids: RemoteRegistryIds,
    private val blocks: Map<Int, Block>,
    private val items: Map<Int, Item>,
    private val blockEntityTypes: Map<Int, BlockEntityType<*>>,
    private val blockEntityAdditions: List<BlockEntityType<*>>,
    private val menus: Map<Int, ContainerType>?,
    private val menuAdditions: List<ContainerType>,
    private val sounds: Map<ResourceLocation, Int>,
    private val arguments: Map<ResourceLocation, Int>,
    private val states: List<BlockState>,
) {
    private val consumed = AtomicBoolean()

    fun commit(): Int {
        check(consumed.compareAndSet(false, true)) { "Remote registry candidate was already consumed." }
        check(!session.registries.blockState.hasNetworkStates) { "A remote registry is already installed." }
        session.registries.block.replaceIds(blocks)
        session.registries.item.replaceIds(items)
        session.registries.blockEntityType.replaceIds(blockEntityTypes, blockEntityAdditions)
        menus?.let { session.registries.containerType.replaceIds(it, menuAdditions) }
        session.registries.soundEvent.clear()
        for ((id, raw) in sounds) session.registries.soundEvent.addItem(id, raw)
        session.registries.argumentType.clear()
        for ((id, raw) in arguments) session.registries.argumentType.addItem(id, raw)
        session.registries.blockState.installNetworkStates(states)
        session.registries.remoteRegistryIds = ids
        return states.size
    }

    companion object {
        fun prepare(session: PlaySession, catalog: RemoteRegistryCatalog): RemoteRegistryMapping = prepare(session,catalog,RemoteRegistryIds.prepare(catalog))

        fun prepare(session: PlaySession, catalog: RemoteRegistryCatalog, ids: RemoteRegistryIds): RemoteRegistryMapping {
            require(ids.sourceFingerprint==catalog.fingerprint) { "Session registry IDs belong to another content catalog." }
            require(session.version.name == catalog.minecraft) { "Remote catalog Minecraft version does not match the session." }
            check(!session.registries.blockState.hasNetworkStates) { "A remote registry is already installed." }
            val remoteBlocks = ids.entries.getValue("minecraft:block").mapKeys { ResourceLocation.of(it.key) }
            val blocks = remoteBlocks.entries.associate { (id, raw) -> raw to requireNotNull(session.registries.block[id]) { "Missing remote block $id" } }
            val items = ids.entries.getValue("minecraft:item").entries.associate { (id, raw) ->
                raw to requireNotNull(session.registries.item[ResourceLocation.of(id)]) { "Missing remote item $id" }
            }
            val orderedBlocks = catalog.blocks.sortedBy { remoteBlocks.getValue(ResourceLocation.of(it.id)) }
            val definitions = orderedBlocks.associate { ResourceLocation.of(it.id) to it.states.map { state -> state.properties } }
            val flattened = RemoteBlockStates.prepare(session, remoteBlocks, definitions)
            val wireIds = orderedBlocks.flatMap { it.states.map { state -> state.networkId } }
            require(wireIds.size == flattened.size && wireIds.toSet() == flattened.indices.toSet()) { "Incomplete authoritative state palette." }
            val states = wireIds.zip(flattened).sortedBy { it.first }.map { it.second }
            require(states.first().block.identifier == ResourceLocation.of("minecraft:air")) { "Remote state zero must be air." }
            val sounds = ids.entries["minecraft:sound_event"].orEmpty().mapKeys { ResourceLocation.of(it.key) }
            val arguments = ids.entries.getValue("minecraft:command_argument_type").mapKeys { ResourceLocation.of(it.key) }
            val additions = ArrayList<BlockEntityType<*>>()
            val blockEntityTypes = ids.entries["minecraft:block_entity_type"].orEmpty().entries.associate { (id, raw) ->
                val identifier = ResourceLocation.of(id)
                val type = session.registries.blockEntityType[identifier] ?: BlockEntityType(identifier,
                    object : BlockEntityFactory<BlockEntity> {
                        override val identifier = identifier
                        // Wire identity only: no unsupported renderer or behavior is advertised.
                        override fun build(session: PlaySession, position: BlockPosition, state: BlockState): BlockEntity? = null
                    }).also { additions += it }
                raw to type
            }
            val menuAdditions = ArrayList<ContainerType>()
            val menus = ids.entries["minecraft:menu"]?.entries?.associate { (id, raw) ->
                val identifier = ResourceLocation.of(id)
                val type = session.registries.containerType[identifier] ?: ContainerType(identifier,
                    DefaultContainerFactories[identifier] ?: ContentContainerFactories.route(identifier)).also { menuAdditions += it }
                raw to type
            }
            return RemoteRegistryMapping(session, ids, blocks, items, blockEntityTypes, additions, menus, menuAdditions, sounds, arguments, states)
        }
    }
}
