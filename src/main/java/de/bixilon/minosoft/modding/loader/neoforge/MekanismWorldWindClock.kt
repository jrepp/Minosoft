/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

/** Retained 20 Hz visual clock, independent of world simulation distance and draw frequency. */
internal class MekanismWorldWindClock {
    private var last: Double? = null
    private var wasActive = false
    private var wasPaused = false
    @Volatile private var phase = 0.0
    val angle get() = phase.toFloat()

    @Synchronized fun sample(ticks: Double, active: Boolean, speed: Float, paused: Boolean): Float {
        require(ticks.isFinite() && ticks >= 0 && ticks < Long.MAX_VALUE.toDouble())
        require(speed.isFinite() && speed >= 0f)
        val previous = last
        if (previous != null && ticks >= previous && active && wasActive && !paused && !wasPaused && speed > 0f) {
            val delta = (ticks-previous) % (360.0/speed)
            phase = (phase + delta*speed)%360.0
        }
        last = ticks; wasActive = active; wasPaused = paused
        return angle
    }
}
