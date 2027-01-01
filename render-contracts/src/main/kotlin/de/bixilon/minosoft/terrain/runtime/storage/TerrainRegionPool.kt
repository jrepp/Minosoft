/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.terrain.runtime.storage

import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import de.bixilon.minosoft.terrain.model.mesh.TerrainMeshArtifact

/** One physically bounded storage arena; several arenas may serve the same spatial region. */
interface TerrainRegionShard : AutoCloseable {
    val storage: TerrainRegionStorage
}

data class TerrainPoolPublication<S : TerrainRegionShard>(
    val shard: S,
    val page: TerrainPublishedPage,
    /** Pool-wide version; per-arena publication IDs can collide when a page migrates. */
    val version: Long,
)

/**
 * Single-owner bounded region storage. Admission is checked before allocating, and a page
 * moves only after the replacement upload succeeds. Prior range leases/fences still retire
 * through their original arena. No OpenGL or world/window state belongs to this owner.
 */
class TerrainRegionPool<S : TerrainRegionShard>(
    private val extent: TerrainRegionExtent,
    private val maximumShards: Int,
    private val create: (TerrainRegionKey) -> S,
) : AutoCloseable {
    private val arenas = ArrayList<S>()
    private val pages = LinkedHashMap<TerrainPageKey, TerrainPoolPublication<S>>()
    private var nextVersion = 1L
    private var closed = false
    var closedAllocationFailures = 0L
        private set
    var closedUploadFailures = 0L
        private set
    var admissionDeferrals = 0L
        private set

    init {
        require(maximumShards > 0) { "Terrain pool shard limit must be positive" }
    }

    val shards: List<S> get() = arenas.toList()
    val size: Int get() = arenas.size
    operator fun get(page: TerrainPageKey): TerrainPoolPublication<S>? = pages[page]

    fun publish(artifact: TerrainMeshArtifact): TerrainPoolPublication<S>? {
        check(!closed) { "Terrain pool is closed" }
        val key = TerrainRegionKey.containing(artifact.identity.page, extent)
        val previous = pages[artifact.identity.page]
        val version = nextVersion
        val followingVersion = Math.incrementExact(version)
        var created = false
        val arena = previous?.shard?.takeIf { it.storage.canPublish(artifact) }
            ?: arenas.firstOrNull { it.storage.key == key && it.storage.canPublish(artifact) }
            ?: run {
                if (arenas.size >= maximumShards) return defer()
                val candidate = create(key)
                val fits = try {
                    require(candidate.storage.key == key) { "Terrain shard has the wrong spatial key" }
                    candidate.storage.canPublish(artifact)
                } catch (failure: Throwable) {
                    try { candidate.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                    throw failure
                }
                if (!fits) {
                    candidate.close()
                    return defer()
                }
                created = true
                arenas += candidate
                candidate
            }
        val published = try {
            arena.storage.publish(artifact)
        } catch (failure: Throwable) {
            if (created) {
                arenas.remove(arena)
                try { retire(arena) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            }
            throw failure
        }
        if (published == null) {
            if (created) {
                arenas.remove(arena)
                retire(arena)
            }
            return defer()
        }
        val result = TerrainPoolPublication(arena, published, version)
        pages[published.key] = result
        nextVersion = followingVersion
        if (previous != null && previous.shard !== arena) previous.shard.storage.remove(published.key)
        return result
    }

    fun remove(page: TerrainPageKey): Boolean {
        check(!closed) { "Terrain pool is closed" }
        val previous = pages.remove(page) ?: return false
        check(previous.shard.storage.remove(page)) { "Terrain pool lost its published page" }
        return true
    }

    /** Closes only empty arenas after their retired allocations and frame leases drain. */
    fun collectRetired(): Int {
        check(!closed) { "Terrain pool is closed" }
        var removed = 0
        val iterator = arenas.iterator()
        while (iterator.hasNext()) {
            val arena = iterator.next()
            arena.storage.collectRetired()
            val metrics = arena.storage.metrics()
            if (metrics.activePages != 0 || metrics.retiredPages != 0) continue
            retire(arena)
            iterator.remove()
            removed++
        }
        return removed
    }

    fun clear(abandon: Boolean = false) {
        check(!closed) { "Terrain pool is closed" }
        var failure: Throwable? = null
        if (!abandon) {
            for (arena in arenas) {
                try { arena.close() } catch (error: Throwable) {
                    failure?.addSuppressed(error) ?: run { failure = error }
                }
            }
        }
        arenas.clear()
        pages.clear()
        nextVersion = 1L
        admissionDeferrals = 0L
        closedAllocationFailures = 0L
        closedUploadFailures = 0L
        failure?.let { throw it }
    }

    override fun close() {
        if (closed) return
        try { clear() } finally { closed = true }
    }

    private fun retire(arena: S) {
        val metrics = arena.storage.metrics()
        closedAllocationFailures = Math.addExact(closedAllocationFailures, metrics.allocationFailures)
        closedUploadFailures = Math.addExact(closedUploadFailures, metrics.uploadFailures)
        arena.close()
    }

    private fun defer(): TerrainPoolPublication<S>? {
        admissionDeferrals = Math.incrementExact(admissionDeferrals)
        return null
    }
}
