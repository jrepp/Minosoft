/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file

import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer

/** Splits an authored GeckoLib glow mask without changing either input buffer. */
object GeckoGlowMask {
    data class Result(val base: TextureBuffer, val glow: TextureBuffer, val selectedPixels: Int)

    fun split(base: TextureBuffer, mask: TextureBuffer): Result {
        require(base.size == mask.size && base.size.x > 0 && base.size.y > 0) { "Glow mask dimensions must match the base texture." }
        val retainedBase = RGBA8Buffer(base.size)
        val glow = RGBA8Buffer(base.size)
        var selected = 0
        for (y in 0 until base.size.y) for (x in 0 until base.size.x) {
            val red = base.getR(x, y); val green = base.getG(x, y); val blue = base.getB(x, y); val alpha = base.getA(x, y)
            val maskAlpha = mask.getA(x, y)
            val marked = maskAlpha != 0 || mask.getR(x, y) != 0 || mask.getG(x, y) != 0 || mask.getB(x, y) != 0
            if (marked) {
                selected++
                retainedBase.setRGBA(x, y, 0, 0, 0, 0)
                glow.setRGBA(x, y, red, green, blue, if (maskAlpha > 0) maskAlpha else alpha)
            } else {
                retainedBase.setRGBA(x, y, red, green, blue, alpha)
                glow.setRGBA(x, y, 0, 0, 0, 0)
            }
        }
        require(selected > 0) { "Glow mask must contain at least one nonzero pixel." }
        return Result(retainedBase, glow, selected)
    }
}
