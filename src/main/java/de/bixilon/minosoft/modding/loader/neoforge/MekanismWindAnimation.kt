/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

/** RenderWindGeneratorItem: one sixteen-degree step per newly observed client tick plus partial tick. */
internal class MekanismWindAnimation {
    private var lastTick=0L
    private var angle=0
    @Synchronized fun sample(ticks: Double, allowed: Boolean, paused: Boolean): Float {
        require(ticks.isFinite() && ticks>=0 && ticks<Long.MAX_VALUE.toDouble())
        val tick=ticks.toLong()
        if(!paused && tick!=lastTick) {
            if(allowed) angle=(angle+16)%360
            lastTick=tick
        }
        return if(paused) angle.toFloat() else ((angle+16*(ticks-tick))%360).toFloat()
    }
}
