/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockShapeSnapshot
import de.bixilon.minosoft.data.registries.shapes.aabb.AABB
import de.bixilon.minosoft.data.registries.shapes.aabb.AABBList

/** Exact BlockSmallTransmitter center and NORMAL/PUSH/PULL segments in source direction order. */
object MekanismCableShapes {
    val fallback = BlockShapeSnapshot(AABB(5/16.0,5/16.0,5/16.0,11/16.0,11/16.0,11/16.0),
        AABB(5/16.0,5/16.0,5/16.0,11/16.0,11/16.0,11/16.0))
    private val segments = listOf(
        listOf(intArrayOf(5,0,11,5)),
        listOf(intArrayOf(5,3,11,5),intArrayOf(6,1,10,3),intArrayOf(7,0,9,1)),
        listOf(intArrayOf(5,4,11,5),intArrayOf(6,2,10,4),intArrayOf(4,0,12,2)),
    )
    fun snapshot(modes: IntArray): BlockShapeSnapshot = snapshot(modes,fallback,segments)
    internal fun snapshot(modes: IntArray,center: BlockShapeSnapshot,segments: List<List<IntArray>>): BlockShapeSnapshot {
        require(modes.size==6 && modes.all { it in 0..3 })
        val boxes=arrayListOf(center.collision as AABB)
        for (side in 0..5) {
            val mode=modes[side];if (mode==3) continue
            for (part in segments[mode]) {
                val lo=part[0]/16.0;val hi=part[2]/16.0
                val near=part[1]/16.0;val far=part[3]/16.0
                boxes+=when(side) {
                    0 -> AABB(lo,near,lo,hi,far,hi)
                    1 -> AABB(lo,1-far,lo,hi,1-near,hi)
                    2 -> AABB(lo,lo,near,hi,hi,far)
                    3 -> AABB(lo,lo,1-far,hi,hi,1-near)
                    4 -> AABB(near,lo,lo,far,hi,hi)
                    else -> AABB(1-far,lo,lo,1-near,hi,hi)
                }
            }
        }
        val shape=if (boxes.size==1) boxes[0] else AABBList(boxes.toTypedArray())
        return BlockShapeSnapshot(shape,shape)
    }
}
