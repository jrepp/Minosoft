/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockShapeSnapshot
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.types.entity.BlockWithEntity
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.api.content.ContentDefinition
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Explicit source-owned data hosts; unsupported remote blocks retain no entity factory. */
object ContentBlockEntities {
    private class Entry(val owner: String, val fallback: BlockShapeSnapshot?, val callback: QuiescentCallback<(PlaySession, BlockPosition, BlockState) -> BlockEntity?>)
    private val publication = ContributionPublication.shared
    private val entries = publication.registry("block-entity-factories", ResourceLocation::class.java, Entry::class.java, 4096) {
        IllegalArgumentException("Duplicate block entity factory: $it")
    }

    fun register(owner: String, id: ResourceLocation, build: (PlaySession, BlockPosition, BlockState) -> BlockEntity?): AutoCloseable {
        return registerOwned(owner,id,null,build)
    }

    fun register(owner: String, id: ResourceLocation, fallback: BlockShapeSnapshot, build: (PlaySession, BlockPosition, BlockState) -> BlockEntity?): AutoCloseable =
        registerOwned(owner,id,fallback,build)

    private fun registerOwned(owner: String, id: ResourceLocation, fallback: BlockShapeSnapshot?, build: (PlaySession, BlockPosition, BlockState) -> BlockEntity?): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256)
        val entry = Entry(owner, fallback, QuiescentCallback(build))
        return entries.register(id, entry, entry.callback::close)
    }

    fun shapeFallback(id: ResourceLocation): BlockShapeSnapshot? = entries.get(id)?.fallback

    fun contains(id: ResourceLocation): Boolean = contains(id, publication.view())
    fun contains(id: ResourceLocation, view: ContributionPublication.View): Boolean = entries.get(id, view) != null

    fun build(session: PlaySession, position: BlockPosition, state: BlockState): BlockEntity? {
        val entry = entries.get(state.block.identifier) ?: return null
        return entry.callback.invoke { it(session, position, state) }
    }
}

class EntityContentBlock(identifier: ResourceLocation, session: PlaySession, definition: ContentDefinition) :
    ContentBlock(identifier, session, definition, contextualShapeFallback = ContentBlockEntities.shapeFallback(identifier)), BlockWithEntity<BlockEntity> {
    override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = ContentBlockEntities.build(session, position, state)

    override fun interact(session: PlaySession, target: BlockTarget,
        hand: Hands, stack: ItemStack?) =
        (target.entity as? de.bixilon.minosoft.data.registries.blocks.types.properties.InteractBlockHandler)?.interact(session,target,hand,stack)
            ?: super<ContentBlock>.interact(session, target, hand, stack)
}
