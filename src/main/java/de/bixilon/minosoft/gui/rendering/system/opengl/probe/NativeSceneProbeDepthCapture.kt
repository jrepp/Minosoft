/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.system.opengl.probe

import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.system.base.buffer.frame.scaledFramebufferSize
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.util.OpenGlScheduledScreenshot
import de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureBoundaries
import de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureReadFormat
import de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureSemantic

/** Uses the existing bounded PBO/fence transfer, not a second readback implementation. */
internal object NativeSceneProbeDepthCapture {
    fun emit(context: RenderContext) {
        val system = context.system as? OpenGlRenderSystem ?: return
        val target = context.framebuffer.main
        val size = scaledFramebufferSize(target.size, target.scale)
        val previous = system.framebuffer
        try {
            system.framebuffer = target.framebuffer
            ScheduledCaptureBoundaries.emit(context, ScheduledCaptureSemantic.PRE_HAND_DEPTH) { region ->
                require(region.width <= 256 && region.height <= 256)
                region.validate(size.x, size.y)
                OpenGlScheduledScreenshot.copy(system, size.y, region,
                    ScheduledCaptureReadFormat.DEPTH_FLOAT, "native:opaque/pre-hand-depth")
            }
        } finally { system.framebuffer = previous }
    }
}
