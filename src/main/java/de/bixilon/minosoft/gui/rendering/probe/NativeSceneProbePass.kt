/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.probe

import de.bixilon.minosoft.gui.rendering.graph.RenderGraphBuilder
import de.bixilon.minosoft.gui.rendering.graph.RenderOwnerId
import de.bixilon.minosoft.gui.rendering.graph.RenderPass
import de.bixilon.minosoft.gui.rendering.graph.RenderPassId
import de.bixilon.minosoft.gui.rendering.graph.RenderPhase
import de.bixilon.minosoft.gui.rendering.system.opengl.probe.NativeSceneProbeDepthCapture
import de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureBoundaries
import de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureSemantic

/** Native opaque depth before foreground, media and late overlays can alter it. */
object NativeSceneProbePass {
    fun add(builder: RenderGraphBuilder<de.bixilon.minosoft.gui.rendering.renderer.renderer.pipeline.FrameGraphExecution>) {
        builder.add(RenderPass(
            id = RenderPassId("minosoft:probe/native-opaque-depth"),
            owner = RenderOwnerId("minosoft:scene-probes"),
            phase = RenderPhase.DEPTH_BEFORE_TRANSLUCENT,
            order = Int.MIN_VALUE,
            enabled = { execution -> ScheduledCaptureBoundaries.wants(execution.context, ScheduledCaptureSemantic.PRE_HAND_DEPTH) },
            draw = { execution -> NativeSceneProbeDepthCapture.emit(execution.context) },
        ))
    }
}
