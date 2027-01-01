/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.registries.blocks.types.properties.shape

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.shapes.shape.Shape

/** Null fallback retains ordinary static shape semantics. A declared profile bypasses full-block shortcuts. */
interface ContextualBlockShape {
    val contextualShapeFallback: BlockShapeSnapshot?
    fun shapeSnapshot(state: BlockState, entity: BlockEntity?): BlockShapeSnapshot? =
        (entity as? BlockEntityShapeProvider)?.blockShapes ?: contextualShapeFallback
}

data class BlockShapeSnapshot(val collision: Shape, val outline: Shape)
interface BlockEntityShapeProvider { val blockShapes: BlockShapeSnapshot }
