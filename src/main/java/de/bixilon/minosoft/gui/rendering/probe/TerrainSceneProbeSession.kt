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

/** Captures only successful production uploads in a fixed, bounded section set. */
class TerrainSceneProbeSession(
    private val context: RenderContext,
    val pages: Set<TerrainPageKey>,
    val engine: SceneProbeDevice,
    private val expectedPublications: Set<TerrainPageKey> = pages,
) : SceneProbeSubmissions.Listener, AutoCloseable {
    data class CapturedMesh(val objectId: Int, val page: TerrainPageKey, val partition: String, val revision: Long, val domain: ProbeDomain)
    private val sourceOrigin = context.camera.offset.offset
    private val ids = LinkedHashMap<Pair<TerrainPageKey, String>, Int>()
    private val captured = LinkedHashMap<Int, CapturedMesh>()
    private val observed = HashSet<TerrainPageKey>()
    private val rejected = LinkedHashMap<TerrainPageKey, String>()
    private var revision = 0L
    private var closed = false
    private val hook: AutoCloseable
    init {
        require(pages.isNotEmpty() && pages.size <= 27)
        hook = SceneProbeSubmissions.register(context, this)
    }
    override fun published(artifact: TerrainMeshArtifact) {
        if (artifact.identity.page !in pages) return
        val page = artifact.identity.page
        // Diagnostic capacity/unsupported ABI must never break a production upload.
        try {
            require(context.camera.offset.offset == sourceOrigin) { "Capture origin changed; start a new probe" }
            revision = Math.incrementExact(revision)
            val candidates = artifact.streams.mapNotNull { stream ->
                val domain = when (stream.material.value.substringAfterLast('/')) {
                    "opaque" -> ProbeDomain.OPAQUE
                    "cutout" -> ProbeDomain.CUTOUT
                    "translucent" -> ProbeDomain.TRANSLUCENT
                    else -> return@mapNotNull null
                }
                val key = page to stream.partitionId
                val id = ids[key] ?: (ids.size + 1).also {
                    require(it <= SceneProbeLimits.MAX_MESHES)
                    ids[key] = it
                }
                TerrainProbeGeometry.decode(stream, id, revision, domain, ProbeVector(
                    (page.x * 16-sourceOrigin.x).toFloat(), (page.y * 16-sourceOrigin.y).toFloat(), (page.z * 16-sourceOrigin.z).toFloat()))?.let { mesh ->
                    mesh to CapturedMesh(id, page, stream.partitionId, revision, domain)
                }
            }
            val retained = candidates.map { it.first.objectId }.toSet()
            captured.values.filter { it.page == page && it.objectId !in retained }.toList().forEach {
                engine.remove(it.objectId); captured.remove(it.objectId)
            }
            for ((mesh, metadata) in candidates) { engine.submit(mesh); captured[mesh.objectId] = metadata }
            observed.add(page); rejected.remove(page)
        } catch (error: Exception) {
            removed(page)
            rejected[page] = (error.message ?: error.javaClass.simpleName).take(192)
        }
    }
    override fun removed(page: TerrainPageKey) {
        captured.values.filter { it.page == page }.toList().forEach { engine.remove(it.objectId); captured.remove(it.objectId) }
        observed.remove(page)
    }
    override fun reset() {
        captured.keys.toList().forEach(engine::remove)
        captured.clear(); observed.clear(); rejected.clear()
    }
    fun meshes(): List<CapturedMesh> = captured.values.toList()
    fun pendingPages(): Int = expectedPublications.count { it !in observed && it !in rejected }
    fun observedPages(): Set<TerrainPageKey> = observed.toSet()
    fun failures(): Map<TerrainPageKey, String> = rejected.toMap()
    fun translations(): Map<Int, ProbeVector> {
        val origin = context.camera.offset.offset
        return captured.values.associate { it.objectId to ProbeVector(
            (it.page.x * 16 - origin.x).toFloat(), (it.page.y * 16 - origin.y).toFloat(), (it.page.z * 16 - origin.z).toFloat()) }
    }
    override fun close() {
        if (closed) return
        closed = true
        hook.close()
        engine.close()
        captured.clear(); observed.clear(); rejected.clear()
    }
}
