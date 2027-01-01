/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.system.base.texture.texture

import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer

/** Bounded alpha union retained independently of image buffers released by GPU upload. */
class TextureAlphaMask private constructor(val width: Int, val height: Int, val pixelWork: Long, private val opaque: BooleanArray) {
    fun pixels(): BooleanArray = opaque.copyOf()

    companion object {
        fun capture(frames: List<TextureBuffer>): TextureAlphaMask {
            require(frames.size in 1..256)
            val width = frames.first().size.x
            val height = frames.first().size.y
            require(width in 1..256 && height in 1..256)
            require(frames.all { it.size.x == width && it.size.y == height })
            val work = width.toLong() * height * frames.size
            require(work <= 2_097_152)
            val opaque = BooleanArray(width * height)
            for (frame in frames) for (y in 0 until height) for (x in 0 until width) {
                if (frame.getRGBA(x, y).alpha > 0) opaque[y * width + x] = true
            }
            return TextureAlphaMask(width, height, work, opaque)
        }
    }
}
