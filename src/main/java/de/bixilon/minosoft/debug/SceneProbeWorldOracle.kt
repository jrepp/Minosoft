/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.debug

import de.bixilon.minosoft.data.registries.blocks.state.BlockStateFlags
import de.bixilon.minosoft.data.registries.blocks.types.fluid.FluidBlock
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.probe.*
import kotlin.math.floor

/** Loaded-world DDA, independent of renderer models, culling and mesh submission. */
internal object SceneProbeWorldOracle {
    data class Result(val status: String, val hit: ProbeHit? = null, val block: String? = null,
        val x: Int? = null, val y: Int? = null, val z: Int? = null, val assetResolved: Boolean? = null)
    fun trace(context: RenderContext, ray: ProbeRay): Result {
        require(ray.domain == ProbeDomain.OPAQUE)
        val offset = context.camera.offset.offset
        val world = context.session.world
        var distance = ray.near
        var last: BlockPosition? = null
        repeat(128) {
            if (distance > minOf(ray.far, 64f)) return Result("BOUNDED_MISS")
            val point = ray.origin + ray.direction * distance
            val x = floor(point.x.toDouble()).toInt(); val y = floor(point.y.toDouble()).toInt(); val z = floor(point.z.toDouble()).toInt()
            val position = BlockPosition(x + offset.x, y + offset.y, z + offset.z)
            if (position == last) return Result("NUMERIC_BOUNDARY")
            last = position
            if (world.chunks[position.chunkPosition] == null) return Result("UNLOADED")
            val state = world[position]
            if (state != null && state.block !is FluidBlock) {
                val identifier = state.block.identifier.toString()
                // Non-cubic and alpha-tested content needs its own independent authored oracle.
                if (BlockStateFlags.FULL_OPAQUE !in state.flags || BlockStateFlags.FULL_OUTLINE !in state.flags) {
                    return Result("UNSUPPORTED_SURFACE", block = identifier, x = position.x, y = position.y, z = position.z,
                        assetResolved = state.block.model != null || state.model != null)
                }
                val hit = ProbeBox(ProbeBounds(ProbeVector(x.toFloat(), y.toFloat(), z.toFloat()),
                    ProbeVector(x + 1f, y + 1f, z + 1f)), 1, 1, ProbeDomain.OPAQUE).hit(ray)
                if (hit != null) return Result("QUALIFIED_CUBE", hit, identifier, position.x, position.y, position.z, state.block.model != null || state.model != null)
            }
            var next = Float.POSITIVE_INFINITY
            for (axis in 0..2) {
                val d = ray.direction[axis]
                if (d == 0f) continue
                val p = point[axis]
                val boundary = if (d > 0f) floor(p.toDouble()).toFloat() + 1f else floor(p.toDouble()).toFloat()
                next = minOf(next, (boundary - p) / d)
            }
            if (!next.isFinite()) return Result("NUMERIC_BOUNDARY")
            distance += next + 0.0001f
        }
        return Result("STEP_LIMIT")
    }
}
