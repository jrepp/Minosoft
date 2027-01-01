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

import org.lwjgl.opengl.GL33.glGetUniformLocation

/** Linked-program-owned locations. No string lookups or location queries during submission. */
internal class OpenGlProbeBindings(val program: Int, tracing: Boolean) {
    var locationQueries = 0
        private set
    val geometry = location("geometry")
    val nodes = if (tracing) location("nodes") else -1
    val objectId = location("objectId")
    val materialId = location("materialId")
    val translation = location("translation")
    val rays = if (tracing) location("rays") else -1
    val domain = if (tracing) location("domain") else -1
    val nodeCount = if (tracing) location("nodeCount") else -1
    val viewProjection = if (!tracing) location("viewProjection") else -1
    val eye = if (!tracing) location("eye") else -1
    val depthOffset = if (!tracing) location("depthOffset") else -1
    private fun location(name: String): Int {
        locationQueries++
        return glGetUniformLocation(program, name).also { check(it >= 0) { "Missing probe parameter $name" } }
    }
}
