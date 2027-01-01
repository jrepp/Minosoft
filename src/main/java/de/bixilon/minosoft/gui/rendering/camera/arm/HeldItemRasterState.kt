/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.camera.arm

import de.bixilon.minosoft.gui.rendering.system.base.RenderSystem
import de.bixilon.minosoft.gui.rendering.system.base.RenderingCapabilities

/** Flat item primitives have one plane; preserve the caller's raster state around their draw. */
internal object HeldItemRasterState {
    inline fun <T> draw(system: RenderSystem, flat: Boolean, block: () -> T): T {
        if (!flat) return block()
        val previous = system[RenderingCapabilities.FACE_CULLING]
        system[RenderingCapabilities.FACE_CULLING] = false
        try { return block() }
        finally { system[RenderingCapabilities.FACE_CULLING] = previous }
    }
}
