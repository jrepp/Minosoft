/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.graph

import kotlin.math.sqrt

/** A horizontal distant radius must also fit the corner of its square source footprint. */
object WorldViewDistance {
    fun distantFarPlane(renderDistanceBlocks: Int): Float {
        require(renderDistanceBlocks > 0) { "Distant render distance must be positive" }
        return Math.addExact(renderDistanceBlocks, 512).toFloat() * sqrt(2.0f)
    }

    /** All geometry sharing one depth attachment must use the same near/far encoding. */
    fun sharedNativeFarPlane(nativeFar: Float, distantDistanceBlocks: Int): Float {
        require(nativeFar.isFinite() && nativeFar > 0.0f) { "Native far plane must be finite and positive" }
        require(distantDistanceBlocks >= 0) { "Distant distance must not be negative" }
        return if (distantDistanceBlocks == 0) nativeFar else maxOf(nativeFar, distantFarPlane(distantDistanceBlocks))
    }
}
