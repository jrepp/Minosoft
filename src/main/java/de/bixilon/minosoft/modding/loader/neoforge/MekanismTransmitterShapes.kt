/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockShapeSnapshot
import de.bixilon.minosoft.data.registries.shapes.aabb.AABB

/** Pinned BlockLargeTransmitter center and source NORMAL/PUSH/PULL segments. */
object MekanismTransmitterShapes {
    val fallback=BlockShapeSnapshot(AABB(.25,.25,.25,.75,.75,.75),AABB(.25,.25,.25,.75,.75,.75))
    private val segments=listOf(
        listOf(intArrayOf(4,0,12,4)),
        listOf(intArrayOf(4,3,12,4),intArrayOf(5,1,11,3),intArrayOf(6,0,10,1)),
        listOf(intArrayOf(4,3,12,4),intArrayOf(5,2,11,3),intArrayOf(3,0,13,2)),
    )
    fun snapshot(modes: IntArray)=MekanismCableShapes.snapshot(modes,fallback,segments)
}
