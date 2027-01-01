/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.world.structure

import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import java.util.Collections

/** Descriptive native palette, not an executable world edit or source-specific formation rule. */
class BlockStructure(val sizeX: Int,val sizeY: Int,val sizeZ: Int,parts: List<Part>) {
    data class Part(val x: Int,val y: Int,val z: Int,val state: BlockState,val nbt: ImmutableNbtCompound? = null)
    val parts: List<Part>
    init {
        require(sizeX in 1..256 && sizeY in 1..256 && sizeZ in 1..256)
        val volume=Math.multiplyExact(Math.multiplyExact(sizeX,sizeY),sizeZ)
        require(parts.size<=minOf(volume,65_536))
        val positions=HashSet<Int>()
        for(part in parts) {
            require(part.x in 0 until sizeX && part.y in 0 until sizeY && part.z in 0 until sizeZ)
            require(positions.add(part.x or (part.y shl 8) or (part.z shl 16))) { "Duplicate structure position." }
        }
        this.parts=Collections.unmodifiableList(ArrayList(parts))
    }
}
