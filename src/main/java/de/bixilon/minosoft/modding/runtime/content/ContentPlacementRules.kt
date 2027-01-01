/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.types.Block
import de.bixilon.minosoft.data.registries.blocks.types.properties.ReplaceableBlock
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication

data class ContentPlacementContext(val session: PlaySession, val block: Block, val target: BlockTarget,
    val position: BlockPosition, val stack: ItemStack)

/** Owned source behavior ends at a validated native state, before inventory/world prediction. */
object ContentPlacementRules {
    private class Entry(val owner: String, val callback: QuiescentCallback<(ContentPlacementContext) -> BlockState?>)
    private val publication = ContributionPublication.shared
    private val entries = publication.registry("placement-rules", ResourceLocation::class.java, Entry::class.java, 4096) {
        IllegalArgumentException("Duplicate placement rule: $it")
    }

    fun register(owner: String, id: ResourceLocation, rule: (ContentPlacementContext) -> BlockState?): AutoCloseable {
        require(owner.isNotBlank() && owner.length<=256)
        val entry = Entry(owner, QuiescentCallback(rule))
        return entries.register(id, entry, entry.callback::close)
    }

    fun contains(id: ResourceLocation): Boolean = contains(id, publication.view())
    fun contains(id: ResourceLocation, view: ContributionPublication.View): Boolean = entries.get(id, view) != null

    fun predict(session: PlaySession, block: Block, target: BlockTarget, stack: ItemStack): BlockState {
        val entry = entries.get(block.identifier) ?: return block.states.default
        val replaces = target.state.block as? ReplaceableBlock
        val position = if (replaces?.canReplace(session,target.state,target.blockPosition)==true) target.blockPosition else target.blockPosition+target.direction
        val context = ContentPlacementContext(session,block,target,position,stack)
        val candidate = entry.callback.invoke { it(context) } ?: return block.states.default
        require(candidate.block === block && block.states.any { it === candidate }) { "Placement rule returned a foreign or unpublished state" }
        return candidate
    }
}
