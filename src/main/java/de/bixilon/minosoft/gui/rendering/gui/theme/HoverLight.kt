/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.gui.theme

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * How a control reacts to the pointer: a light that fades in around it, and one glint when it arrives.
 * Nothing moves while the pointer rests, so an idle menu is not redrawn.
 */
class HoverLight(private val time: TimeSource = TimeSource.Monotonic) {
    private var hovered = false
    private var changed: TimeMark? = null
    private var from = 0.0f

    /** Where the light is centred, from the left of the control. */
    var x = 0.0f
        private set
    var level = 0.0f
        private set

    /** Progress of the glint, or null when there is none. */
    var glint: Float? = null
        private set

    fun enter(x: Float) {
        this.x = x
        if (hovered) return
        hovered = true
        restart()
    }

    fun move(x: Float) {
        this.x = x
    }

    fun leave() {
        if (!hovered) return
        hovered = false
        restart()
    }

    private fun restart() {
        from = level
        changed = time.markNow()
    }

    /** Returns true when the control looks different from the last call. */
    fun advance(): Boolean {
        val elapsed = changed?.elapsedNow() ?: return false
        val previous = level
        val previousGlint = glint
        val target = if (hovered) 1.0f else 0.0f
        val fade = progress(elapsed, if (hovered) FADE_IN else FADE_OUT)
        level = from + (target - from) * fade
        glint = if (hovered) progress(elapsed, GLINT).takeIf { it < 1.0f } else null
        if (fade >= 1.0f && glint == null) changed = null
        return level != previous || glint != previousGlint
    }

    private fun progress(elapsed: Duration, length: Duration) = (elapsed / length).toFloat().coerceIn(0.0f, 1.0f)

    private companion object {
        val FADE_IN = 120.milliseconds
        val FADE_OUT = 220.milliseconds
        val GLINT = 420.milliseconds
    }
}
