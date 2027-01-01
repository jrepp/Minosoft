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

/** Backend-neutral synchronous submission contract; device realization owns its GPU resources. */
interface SceneProbeDevice : AutoCloseable {
    fun submit(mesh: ProbeMesh): Boolean
    fun remove(objectId: Int): Boolean
    fun cast(rays: List<ProbeRay>, translations: Map<Int, ProbeVector> = emptyMap()): List<ProbeObservation>
    fun raster(
        width: Int, height: Int, viewProjection: FloatArray, eye: ProbeVector,
        domain: ProbeDomain, translations: Map<Int, ProbeVector> = emptyMap(),
        suppressedObject: Int? = null, depthOffset: Float = 0f,
    ): List<ProbeObservation>
    fun metrics(): SceneProbeMetrics
}

data class SceneProbeMetrics(
    val meshes: Int, val geometryBytes: Long, val uploads: Long, val uploadedBytes: Long, val casts: Long,
    val targetStorageBytes: Long, val targetStorageAllocations: Long,
)

object SceneProbeLimits {
    const val MAX_RAYS = 256
    const val MAX_MESHES = 128
}
