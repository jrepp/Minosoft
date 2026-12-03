/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.terrain.model.coverage

import de.bixilon.minosoft.terrain.model.identity.TerrainDomain
import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerrainCoverageMaskingTest {
    private val policy = TerrainCoverageTransitionPolicy(true, 8)

    @Test
    fun `distant fallback survives every incomplete reveal step`() {
        val distant = page(TerrainDomain.DISTANT, x = 3L, z = -2L)
        for (age in 0 until policy.durationFrames) {
            val covered = snapshot(listOf(cell(x = 3L, z = -2L, coverageAge = age)))
            assertTrue(TerrainCoveragePageMask(covered, policy).drawDistant(distant))
        }
        assertFalse(TerrainCoveragePageMask(snapshot(listOf(cell(x = 3L, z = -2L, coverageAge = policy.durationFrames))), policy).drawDistant(distant))
    }

    @Test
    fun `new ready coverage overlaps then deterministically excludes distant`() {
        val start = TerrainCoverageMasking.decide(cell(TerrainCoverageState.READY, coverageAge = 0), policy)
        val middle = TerrainCoverageMasking.decide(cell(TerrainCoverageState.READY, coverageAge = 4), policy)
        val complete = TerrainCoverageMasking.decide(cell(TerrainCoverageState.READY, coverageAge = 8), policy)

        assertEquals(0.0, start.nearWeight)
        assertEquals(0.5, middle.nearWeight)
        assertTrue(middle.drawNear && middle.drawDistant)
        assertEquals(1.0, complete.nearWeight)
        assertFalse(complete.drawDistant)
    }

    @Test
    fun `retirement reverses overlap and absent coverage keeps distant`() {
        val middle = TerrainCoverageMasking.decide(
            cell(TerrainCoverageState.RETIRING, transitionAge = 4, coverageAge = 20),
            policy,
        )
        assertEquals(0.5, middle.nearWeight)
        assertEquals(0.5, middle.distantWeight)
        assertEquals(
            TerrainCoverageMaskDecision(false, true, 0.0, 1.0),
            TerrainCoverageMasking.decide(null, policy),
        )
    }

    @Test
    fun `disabled transition is conservative overlap`() {
        val decision = TerrainCoverageMasking.decide(
            cell(TerrainCoverageState.READY, coverageAge = 100),
            TerrainCoverageTransitionPolicy.CONSERVATIVE_OVERLAP,
        )
        assertTrue(decision.drawNear && decision.drawDistant)
        assertEquals(1.0, decision.nearWeight)
        assertEquals(1.0, decision.distantWeight)
    }

    @Test
    fun `page mask requires complete base coverage and fails open across worlds`() {
        val distant = page(TerrainDomain.DISTANT, detail = 1, x = -1L, z = 0L)
        val complete = listOf(
            cell(x = -2L, z = 0L, coverageAge = 100),
            cell(x = -1L, z = 0L, coverageAge = 100),
            cell(x = -2L, z = 1L, coverageAge = 100),
            cell(x = -1L, z = 1L, coverageAge = 100),
        )

        assertFalse(TerrainCoveragePageMask(snapshot(complete), policy).drawDistant(distant))
        assertTrue(TerrainCoveragePageMask(snapshot(complete.dropLast(1)), policy).drawDistant(distant))
        assertTrue(
            TerrainCoveragePageMask(snapshot(complete), policy).drawDistant(distant.copy(worldEpoch = 2L)),
        )
    }

    @Test
    fun `page relationship distinguishes partial coarse ownership without hiding its hole`() {
        for (detail in 0..2) {
            val distant = page(TerrainDomain.DISTANT, detail = detail, x = -1L, z = -1L)
            val span = 1L shl detail
            val cells = buildList {
                for (z in -span until 0L) {
                    for (x in -span until 0L) add(cell(x = x, z = z, coverageAge = 100))
                }
            }
            val mask = TerrainCoveragePageMask(snapshot(cells), policy)

            assertEquals(TerrainCoverageRelationship.FULL, mask.relationship(distant))
            assertFalse(mask.drawDistant(distant))
            if (cells.size > 1) {
                val partial = TerrainCoveragePageMask(snapshot(cells.dropLast(1)), policy)
                assertEquals(TerrainCoverageRelationship.PARTIAL, partial.relationship(distant))
                assertTrue(partial.drawDistant(distant), "Partial detail-$detail coverage must fail open")
            }
        }
    }

    @Test
    fun `detail two page with fifteen ready cells and one pending cell is partial`() {
        val distant = page(TerrainDomain.DISTANT, detail = 2, x = 3L, z = -2L)
        val cells = buildList {
            for (z in -8L until -4L) {
                for (x in 12L until 16L) {
                    add(
                        if (x == 15L && z == -5L) {
                            cell(
                                TerrainCoverageState.UPLOAD_PENDING,
                                coverageAge = 0,
                                x = x,
                                z = z,
                                contributesCoverage = false,
                            )
                        } else {
                            cell(x = x, z = z, coverageAge = 100)
                        },
                    )
                }
            }
        }
        val mask = TerrainCoveragePageMask(snapshot(cells), policy)

        assertEquals(TerrainCoverageRelationship.PARTIAL, mask.relationship(distant))
        assertTrue(mask.drawDistant(distant))
    }

    @Test
    fun `relationship fails open for absent wrong epoch unsupported and overflowing spans`() {
        val covered = snapshot(listOf(cell(x = 0L, z = 0L, coverageAge = 100)))
        val mask = TerrainCoveragePageMask(covered, policy)

        assertEquals(
            TerrainCoverageRelationship.NONE,
            TerrainCoveragePageMask(snapshot(emptyList()), policy)
                .relationship(page(TerrainDomain.DISTANT)),
        )
        assertEquals(
            TerrainCoverageRelationship.NONE,
            mask.relationship(page(TerrainDomain.DISTANT).copy(worldEpoch = 2L)),
        )
        assertEquals(
            TerrainCoverageRelationship.NONE,
            mask.relationship(page(TerrainDomain.DISTANT, detail = 31)),
        )
        assertEquals(
            TerrainCoverageRelationship.NONE,
            mask.relationship(page(TerrainDomain.DISTANT, detail = 2, x = Long.MAX_VALUE)),
        )
    }

    @Test
    fun `page mask transition is deterministic and retains failed replacement coverage`() {
        val distant = page(TerrainDomain.DISTANT, x = 4L, z = -3L)
        val initial = TerrainCoveragePageMask(
            snapshot(listOf(cell(x = 4L, z = -3L, coverageAge = 0))),
            policy,
        )
        val settledCell = cell(x = 4L, z = -3L, coverageAge = policy.durationFrames)
        val settled = TerrainCoveragePageMask(snapshot(listOf(settledCell)), policy)
        val replacement = TerrainCoveragePageMask(
            snapshot(
                listOf(
                    settledCell.copy(
                        state = TerrainCoverageState.BUILDING,
                        transitionAgeFrames = 1,
                        contributesCoverage = true,
                    ),
                ),
            ),
            policy,
        )

        assertTrue(initial.drawDistant(distant))
        assertFalse(settled.drawDistant(distant))
        assertFalse(replacement.drawDistant(distant))
        assertEquals(settled.drawDistant(distant), settled.drawDistant(distant))
    }

    @Test
    fun `named seam motion lifecycle is deterministic and never exposes a hole`() {
        val tracker = TerrainCoverageTracker(worldEpoch = 1L, providerGeneration = 1L)
        val near = page(TerrainDomain.NEAR, x = 3L, z = -2L)
        val distant = page(TerrainDomain.DISTANT, x = 3L, z = -2L)

        tracker.transition(near, TerrainCoverageState.REQUESTED, true, frame = 0L)
        tracker.transition(near, TerrainCoverageState.BUILDING, true, frame = 1L)
        tracker.transition(near, TerrainCoverageState.UPLOAD_PENDING, true, frame = 2L)
        assertVisiblePair(tracker.snapshot(2L), distant, expectedNear = false, expectedDistant = true)

        tracker.transition(near, TerrainCoverageState.READY, true, frame = 3L)
        var previousDistant = true
        for (frame in 3L..11L) {
            val snapshot = tracker.snapshot(frame)
            val first = TerrainCoveragePageMask(snapshot, policy).drawDistant(distant)
            val second = TerrainCoveragePageMask(snapshot, policy).drawDistant(distant)
            assertEquals(first, second)
            assertTrue(previousDistant || !first, "Settled coverage re-exposed a distant page")
            assertTrue(TerrainCoverageMasking.decide(snapshot.cells.single(), policy).drawNear || first)
            if (frame == 3L) assertTrue(first)
            if (frame == 11L) assertFalse(first)
            previousDistant = first
        }

        // A failed replacement returns to REQUESTED while retaining the exact
        // settled spatial age, so distant geometry does not flash back in.
        tracker.transition(near, TerrainCoverageState.REQUESTED, true, frame = 12L)
        tracker.transition(near, TerrainCoverageState.BUILDING, true, frame = 13L)
        tracker.transition(near, TerrainCoverageState.REQUESTED, true, frame = 14L)
        assertVisiblePair(tracker.snapshot(14L), distant, expectedNear = true, expectedDistant = false)

        tracker.transition(near, TerrainCoverageState.BUILDING, true, frame = 15L)
        tracker.transition(near, TerrainCoverageState.UPLOAD_PENDING, true, frame = 16L)
        tracker.transition(near, TerrainCoverageState.READY, true, frame = 17L)
        tracker.transition(near, TerrainCoverageState.RETIRING, true, frame = 18L)
        for (frame in 18L..26L) {
            val snapshot = tracker.snapshot(frame)
            val cell = snapshot.cells.single()
            val nearDecision = TerrainCoverageMasking.decide(cell, policy)
            assertTrue(nearDecision.drawNear || TerrainCoveragePageMask(snapshot, policy).drawDistant(distant))
        }
        tracker.transition(near, TerrainCoverageState.ABSENT, true, frame = 27L)
        assertVisiblePair(tracker.snapshot(27L), distant, expectedNear = false, expectedDistant = true)
    }

    private fun assertVisiblePair(
        snapshot: TerrainCoverageSnapshot,
        distant: TerrainPageKey,
        expectedNear: Boolean,
        expectedDistant: Boolean,
    ) {
        val nearDecision = TerrainCoverageMasking.decide(snapshot.cells.singleOrNull(), policy)
        val drawDistant = TerrainCoveragePageMask(snapshot, policy).drawDistant(distant)
        assertEquals(expectedNear, nearDecision.drawNear)
        assertEquals(expectedDistant, drawDistant)
        assertTrue(nearDecision.drawNear || drawDistant, "Near/distant seam exposed a hole")
    }

    private fun cell(
        state: TerrainCoverageState,
        transitionAge: Int = 0,
        coverageAge: Int,
        x: Long = 0L,
        z: Long = 0L,
        contributesCoverage: Boolean = true,
    ) = TerrainCoverageCell(
        page(TerrainDomain.NEAR, x = x, z = z),
        state,
        true,
        transitionAge,
        contributesCoverage,
        coverageAge,
    )

    private fun cell(
        x: Long,
        z: Long,
        coverageAge: Int,
    ) = cell(TerrainCoverageState.READY, coverageAge = coverageAge, x = x, z = z)

    private fun snapshot(cells: List<TerrainCoverageCell>) = TerrainCoverageSnapshot(
        worldEpoch = 1L,
        revision = 1L,
        providerGeneration = 1L,
        cells = cells,
    )

    private fun page(
        domain: TerrainDomain,
        detail: Int = 0,
        x: Long = 0L,
        z: Long = 0L,
    ) = TerrainPageKey(domain, detail, x, 0L, z, 1L)
}
