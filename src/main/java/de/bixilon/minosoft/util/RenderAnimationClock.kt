/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.util

/** Shared monotonic client time, independent of world day or source animation format. */
object RenderAnimationClock {
    private val origin = System.nanoTime()
    fun ticks(): Double = (System.nanoTime() - origin).coerceAtLeast(0L) / 50_000_000.0
}
