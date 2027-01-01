/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.registries.blocks.types.properties.shape

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.shapes.collision.context.CollisionContext
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.state.BlockStateFlags
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import de.bixilon.minosoft.data.registries.shapes.shape.Shape
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** One precedence contract for physics, world intersections and ray targeting. */
object BlockShapeResolver {
    fun collision(session: PlaySession, context: CollisionContext?, position: BlockPosition, state: BlockState, entity: BlockEntity?): Shape? {
        val block=state.block as? CollidableBlock ?: return null
        if (block is ContextualBlockShape && block.contextualShapeFallback!=null) return block.shapeSnapshot(state,entity)?.collision
        if (BlockStateFlags.FULL_COLLISION in state.flags) return Shape.FULL
        return block.collisionShape ?: block.getCollisionShape(state) ?: context?.let {
            block.getCollisionShape(session,it,position,state) ?: entity?.let { entity -> block.getCollisionShape(session,it,position,state,entity) }
        }
    }
    fun outline(session: PlaySession, position: BlockPosition, state: BlockState): Shape? {
        val block=state.block as? OutlinedBlock ?: return null
        if (block is ContextualBlockShape && block.contextualShapeFallback!=null) return block.shapeSnapshot(state,session.world.getBlockEntity(position))?.outline
        if (BlockStateFlags.FULL_OUTLINE in state.flags) return Shape.FULL
        return block.outlineShape ?: block.getOutlineShape(state) ?: block.getOutlineShape(session,position,state) ?:
            session.world.getBlockEntity(position)?.let { block.getOutlineShape(session,position,state,it) }
    }
}
