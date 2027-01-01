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

/** Copy-boundary world oracle; exact raw depth samples are joined by top-left ROI coordinates. */
data class SceneProbeExpectedPixel(
    val x: Int, val y: Int, val status: String, val distance: Float?,
    val normal: ProbeVector?, val block: String?, val assetResolved: Boolean?,
)
data class SceneProbeCaptureEvidence(
    val depthDomain: String,
    val worldWidth: Int,
    val worldHeight: Int,
    val viewProjectionColumnMajor: List<Float>,
    val localEye: ProbeVector,
    val samples: List<SceneProbeExpectedPixel>,
)
