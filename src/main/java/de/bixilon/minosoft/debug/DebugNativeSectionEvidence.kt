/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.debug

import de.bixilon.minosoft.data.world.positions.SectionPosition
import de.bixilon.minosoft.gui.rendering.camera.frustum.FrustumResults
import de.bixilon.minosoft.gui.rendering.chunk.ChunkRenderer
import de.bixilon.minosoft.gui.rendering.terrain.near.NearSurfaceCoverage

/** Render-owned section visibility and surface dependencies; at most 256 distinct heightmap sections. */
object DebugNativeSectionEvidence {
    fun capture(chunks: ChunkRenderer, position: SectionPosition, readyNativeChunk: Boolean) =
        DebugJson.MAPPER.createObjectNode().apply {
            put("x", position.x)
            put("y", position.y)
            put("z", position.z)
            val mesh = chunks.loaded[position]
            val loaded = mesh != null
            val inDistance = chunks.visibility.isInViewDistance(position)
            val frustum = mesh?.let { chunks.visibility.contains(position, it.min, it.max) }
            val visibleCandidate = mesh?.let { candidate ->
                val visible = chunks.visibility.meshes
                if (visible.sections.any { it === candidate }) {
                    true
                } else {
                    var found = false
                    candidate.meshes.forEach { _, part ->
                        if (visible.meshes.any { meshes -> meshes.any { it === part } }) found = true
                    }
                    found
                }
            } ?: false
            put("loadedMesh", loaded)
            put("readyNativeChunk", readyNativeChunk)
            chunks.world.chunks[position.chunkPosition]?.let { chunk ->
                val required = NearSurfaceCoverage.requiredSections(chunk)
                val requiredValues = putArray("requiredSurfaceSections")
                val missingValues = putArray("missingSurfaceSections")
                val uploadedValues = putArray("uploadedSurfaceSections")
                for (height in required.sorted()) {
                    requiredValues.add(height)
                    if (chunks.loaded[SectionPosition.of(position.chunkPosition, height)] == null) {
                        missingValues.add(height)
                    } else {
                        uploadedValues.add(height)
                    }
                }
            }
            put("inViewDistance", inDistance)
            if (frustum == null) putNull("frustum") else put("frustum", frustum.name.lowercase())
            put("visibleCandidate", visibleCandidate)
            put("evidence", DebugRenderQueries.explainNativeVisibility(
                loaded,
                inDistance,
                frustum != null && frustum != FrustumResults.OUTSIDE,
                visibleCandidate,
            ).wireName)
            putNull("submitted")
            put("qualification", "visibility evidence does not prove an exact draw submission")
            put("evidenceGranularity", "conservative_boundary")
            putArray("combinedEvidenceCategories").add("absent_or_awaiting_upload").add("disconnected_or_occluded")
        }

}
