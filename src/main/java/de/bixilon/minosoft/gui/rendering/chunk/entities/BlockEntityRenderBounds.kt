/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk.entities

import de.bixilon.minosoft.data.registries.shapes.aabb.AABB
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.camera.frustum.FrustumCulling

/** Explicit finite local extent for models that must remain visible outside their terrain section. */
data class BlockEntityRenderBounds(val minX: Double, val minY: Double, val minZ: Double,
                                   val maxX: Double, val maxY: Double, val maxZ: Double) {
    init {
        require(listOf(minX,minY,minZ,maxX,maxY,maxZ).all { it.isFinite() && it in -256.0..256.0 })
        require(minX < maxX && minY < maxY && minZ < maxZ)
    }
    fun world(position: BlockPosition) = AABB(position.x+minX,position.y+minY,position.z+minZ,
        position.x+maxX,position.y+maxY,position.z+maxZ)
}

internal object ExtendedBlockEntityVisibility {
    fun select(renderers: Array<BlockEntityRenderer>?, frustum: FrustumCulling): List<BlockEntityRenderer> =
        renderers?.filter { renderer -> renderer.extendedBounds?.let { it.world(renderer.entity.position) in frustum } == true }.orEmpty()
}
