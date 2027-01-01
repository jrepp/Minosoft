/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.probe

/** At most 64 spatially distributed raw depth samples; avoids stride/row aliasing. */
object ProbeDepthSampling {
    fun indices(width: Int, height: Int): IntArray {
        require(width in 1..256 && height in 1..256)
        val columns = minOf(width, 8)
        val rows = minOf(height, 64 / columns)
        return IntArray(columns * rows) { sample ->
            val x = (2 * (sample % columns) + 1) * width / (2 * columns)
            val y = (2 * (sample / columns) + 1) * height / (2 * rows)
            y * width + x
        }
    }
}
