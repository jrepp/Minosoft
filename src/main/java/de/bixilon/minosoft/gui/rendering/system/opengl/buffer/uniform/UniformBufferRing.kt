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

package de.bixilon.minosoft.gui.rendering.system.opengl.buffer.uniform

/**
 * Where to write next. All values are in bytes.
 *
 * @param window the shader can read that much, no matter how much was written
 * @param alignment of the offset
 */
class UniformBufferRing(val capacity: Int, private val window: Int, private val alignment: Int) {
    private var end = window
    var offset = 0
        private set

    init {
        require(alignment > 0) { "Invalid alignment: $alignment" }
        require(window in 1..capacity) { "Window does not fit: $window > $capacity" }
    }

    /** @return if the buffer is full and it starts from the beginning. It needs new memory then. */
    fun next(bytes: Int): Boolean {
        require(bytes in 1..window) { "Invalid size: $bytes" }
        val aligned = Math.multiplyExact(Math.ceilDiv(end, alignment), alignment)
        val full = aligned > capacity - window
        offset = if (full) 0 else aligned
        end = offset + bytes
        return full
    }
}
