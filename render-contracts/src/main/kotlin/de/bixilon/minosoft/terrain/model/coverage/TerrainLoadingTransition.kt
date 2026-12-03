/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.terrain.model.coverage

/** Frame-pinned reveal shared by every surface/material in a newly published column. */
object TerrainLoadingTransition {
    const val DURATION_FRAMES = 24
    const val STEPS = 16

    fun step(startedFrame: Long, frame: Long): Int {
        if (startedFrame < 0L) return STEPS
        if (frame <= startedFrame) return 0
        val age = frame - startedFrame
        if (age >= DURATION_FRAMES) return STEPS
        val linear = age.toDouble() / DURATION_FRAMES
        val eased = linear * linear * (3.0 - 2.0 * linear)
        return (eased * STEPS).toInt().coerceIn(0, STEPS)
    }
}
