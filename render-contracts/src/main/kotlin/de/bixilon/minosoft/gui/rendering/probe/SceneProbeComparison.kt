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

import kotlin.math.abs

enum class ProbeFailure { MISSING_SURFACE, UNEXPECTED_SURFACE, OBJECT_ID, MATERIAL_ID, DEPTH, NORMAL, INVALID_COLOR }

data class ProbeObservation(val hit: ProbeHit?, val finiteColor: Boolean = true, val windowDepth: Float? = null)

data class ProbeComparison(val failures: Set<ProbeFailure>) { val passed: Boolean get() = failures.isEmpty() }

/** Metric distance and identity are checked per domain, before judging final shaded color. */
object SceneProbeComparison {
    fun compare(expected: ProbeHit?, observed: ProbeObservation, distanceTolerance: Float = 0.002f): ProbeComparison {
        require(distanceTolerance.isFinite() && distanceTolerance >= 0f)
        val failures = linkedSetOf<ProbeFailure>()
        val actual = observed.hit
        if (!observed.finiteColor) failures += ProbeFailure.INVALID_COLOR
        if (expected != null && actual == null) failures += ProbeFailure.MISSING_SURFACE
        if (expected == null && actual != null) failures += ProbeFailure.UNEXPECTED_SURFACE
        if (expected != null && actual != null) {
            if (expected.objectId != actual.objectId) failures += ProbeFailure.OBJECT_ID
            if (expected.materialId != actual.materialId) failures += ProbeFailure.MATERIAL_ID
            if (abs(expected.distance - actual.distance) > distanceTolerance) failures += ProbeFailure.DEPTH
            if (expected.normal.dot(actual.normal) < 0.99f) failures += ProbeFailure.NORMAL
        }
        return ProbeComparison(failures)
    }
}

enum class ProbeSubmissionStage { EXPECTED, ASSET_RESOLVED, MESH_BUILT, UPLOADED, SELECTED, DRAWN }

data class ProbeStageEvidence(val objectId: Int, val revision: Long, val frame: Long, val stages: Set<ProbeSubmissionStage>) {
    init { require(objectId in 1..ProbeHit.MAX_ID && revision >= 0 && frame >= 0) }
    /** Evidence of a later stage does not imply earlier stages or visible pixels. */
    fun firstMissing(): ProbeSubmissionStage? = ProbeSubmissionStage.entries.firstOrNull { it !in stages }
}
