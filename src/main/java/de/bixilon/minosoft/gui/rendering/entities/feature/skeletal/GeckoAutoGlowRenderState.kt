/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.entities.feature.skeletal

import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.system.base.DepthFunctions
import de.bixilon.minosoft.gui.rendering.system.base.RenderSystem

/** State used by GeckoLib's automatic glow pass after its base texture is split. */
object GeckoAutoGlowRenderState {
    fun apply(system: RenderSystem) = system.reset(
        blending = true,
        faceCulling = false,
        depthMask = true,
        sourceRGB = BlendingFunctions.SOURCE_ALPHA,
        destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
        sourceAlpha = BlendingFunctions.ONE,
        destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
        depth = DepthFunctions.LESS_OR_EQUAL,
    )
}
