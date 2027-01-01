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

import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import de.bixilon.minosoft.terrain.model.mesh.TerrainMeshArtifact

/** Opt-in publication tap; inactive production work pays one volatile null check. */
object SceneProbeSubmissions {
    interface Listener {
        fun published(artifact: TerrainMeshArtifact)
        fun removed(page: TerrainPageKey)
        fun reset()
    }
    private class Registration(val context: RenderContext, val listener: Listener)
    private val active = java.util.concurrent.atomic.AtomicReference<Registration?>()
    fun register(context: RenderContext, listener: Listener): AutoCloseable {
        check(Thread.currentThread() === context.thread)
        val registration = Registration(context, listener)
        check(active.compareAndSet(null, registration)) { "A scene geometry probe already owns the publication tap" }
        return AutoCloseable { active.compareAndSet(registration, null) }
    }
    fun published(context: RenderContext, artifact: TerrainMeshArtifact) {
        active.get()?.takeIf { it.context === context }?.listener?.published(artifact)
    }
    fun removed(context: RenderContext, page: TerrainPageKey) {
        active.get()?.takeIf { it.context === context }?.listener?.removed(page)
    }
    fun reset(context: RenderContext) {
        active.get()?.takeIf { it.context === context }?.listener?.reset()
    }
}
