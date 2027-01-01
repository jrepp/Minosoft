/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.terrain.distant

import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.renderer.renderer.RendererManager
import de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderPipelineRegistry

/** Shader-off geometry shares the host target; Iris retains its separate DH depth domain. */
internal fun RenderContext.nativeDistantTerrain(): DistantTerrainRenderer? {
    // Headless fixtures may allocate a RenderContext without invoking its constructor.
    val pipeline: ShaderPipelineRegistry? = shaderPipeline
    if (pipeline?.plan() != null) return null
    val renderers: RendererManager? = renderer
    if (renderers == null) return null
    for (candidate in renderers) {
        if (candidate is DistantTerrainRenderer && candidate.presentationEnabled) return candidate
    }
    return null
}

internal fun RenderContext.nativeDistantFogRange(): DistantFogRange? {
    val distant = nativeDistantTerrain() ?: return null
    val seam = (session.world.view.viewDistance + 1.0f) * 16.0f
    val end = distant.renderDistanceBlocks.toFloat()
    if (!distantFrontierDrawable(seam, end)) return null
    return distantFogRange(false, 0.0f, 1.0f, seam, end)
}
