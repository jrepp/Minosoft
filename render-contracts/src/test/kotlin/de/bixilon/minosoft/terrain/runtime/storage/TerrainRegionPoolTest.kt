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

import de.bixilon.minosoft.terrain.model.identity.TerrainBuildIdentity
import de.bixilon.minosoft.terrain.model.identity.TerrainDomain
import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import de.bixilon.minosoft.terrain.model.material.TerrainSemanticMaterialId
import de.bixilon.minosoft.terrain.model.mesh.TerrainArtifactStream
import de.bixilon.minosoft.terrain.model.mesh.TerrainMeshArtifact
import de.bixilon.minosoft.terrain.runtime.TerrainDeviceRuntimeId
import de.bixilon.minosoft.terrain.runtime.TerrainProcessScopeId
import de.bixilon.minosoft.terrain.runtime.TerrainSubmission
import de.bixilon.minosoft.terrain.runtime.TerrainSubmissionCompletion
import de.bixilon.minosoft.terrain.runtime.TerrainSubmissionSerial
import de.bixilon.minosoft.terrain.runtime.TerrainSubmissionState
import org.junit.jupiter.api.assertThrows
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TerrainRegionPoolTest {
    private val deviceId = TerrainDeviceRuntimeId(TerrainProcessScopeId(1L), 2L)
    private val material = TerrainSemanticMaterialId("minosoft:opaque")
    private val extent = TerrainRegionExtent(8, 8, 8)
    private val completion = Completion(deviceId)
    private val created = ArrayList<Shard>()
    private var failNextUpload = false

    @Test
    fun `full arena spills within global bound and migrates only after successful upload`() {
        pool(2).use { pool ->
            val first = artifact(1L).use { assertNotNull(pool.publish(it)) }
            val other = artifact(2L, page(1)).use { assertNotNull(pool.publish(it)) }
            assertSame(first.shard, other.shard)
            failNextUpload = true
            artifact(3L).use { assertThrows<IllegalStateException> { pool.publish(it) } }
            assertSame(first, pool[page()])
            assertEquals(1, pool.size)
            assertEquals(1, created.last().closes)
            assertEquals(1L, pool.closedUploadFailures)
            val replacement = artifact(4L).use { assertNotNull(pool.publish(it)) }
            assertTrue(replacement.shard !== first.shard)
            assertTrue(replacement.version > other.version)
            assertEquals(1L, replacement.page.publicationId)
            assertNull(first.shard.storage.get(page()))
            assertEquals(2, pool.size)
            assertEquals(0L, pool.shards.sumOf { it.storage.metrics().allocationFailures })
        }
        assertTrue(created.all { it.closes == 1 })
    }

    @Test
    fun `migration keeps old arena until both cpu lease and gpu submission retire`() {
        pool(2).use { pool ->
            val first = artifact(1L).use { assertNotNull(pool.publish(it)) }
            val lease = first.shard.storage.acquire(listOf(page()))
            lease.submit(TerrainSubmission(deviceId, TerrainSubmissionSerial(1L)))
            artifact(2L, page(1)).use { assertNotNull(pool.publish(it)) }
            artifact(3L).use { assertNotNull(pool.publish(it)) }
            assertTrue(pool.remove(page(1)))
            assertEquals(0, pool.collectRetired())
            lease.close()
            assertEquals(0, pool.collectRetired())
            assertEquals(0, first.shard.closes)
            completion.states[TerrainSubmissionSerial(1L)] = TerrainSubmissionState.COMPLETE
            assertEquals(1, pool.collectRetired())
            assertEquals(1, first.shard.closes)
            assertEquals(1, pool.size)
        }
    }

    @Test
    fun `global cap defers admission without losing published pages or reporting allocator failures`() {
        pool(1).use { pool ->
            val first = artifact(1L).use { assertNotNull(pool.publish(it)) }
            artifact(2L, page(1)).use { assertNotNull(pool.publish(it)) }
            artifact(3L).use { assertNull(pool.publish(it)) }
            artifact(4L, page(8)).use { assertNull(pool.publish(it)) }
            assertSame(first, pool[page()])
            assertEquals(1, created.size)
            assertEquals(2L, pool.admissionDeferrals)
            assertEquals(0L, first.shard.storage.metrics().allocationFailures)
            assertTrue(pool.remove(page(1)))
            assertFalse(pool.remove(page(1)))
            artifact(5L).use { assertNotNull(pool.publish(it)) }
        }
    }

    @Test
    fun `oversized candidate is closed and generation clear is reusable`() {
        val pool = pool(2)
        artifact(1L, vertexBytes = 20).use { assertNull(pool.publish(it)) }
        assertEquals(0, pool.size)
        assertEquals(1, created.single().closes)
        artifact(2L).use { assertNotNull(pool.publish(it)) }
        pool.clear()
        assertNull(pool[page()])
        assertEquals(0, pool.size)
        assertEquals(0L, pool.admissionDeferrals)
        artifact(3L).use { assertNotNull(pool.publish(it)) }
        pool.close()
        pool.close()
        assertTrue(created.all { it.closes == 1 })
        artifact(4L).use { assertThrows<IllegalStateException> { pool.publish(it) } }
    }

    @Test
    fun `non-current context abandonment does not invoke device cleanup`() {
        val pool = pool(1)
        artifact(1L).use { assertNotNull(pool.publish(it)) }
        pool.clear(abandon = true)
        assertEquals(0, created.single().closes)
        assertEquals(0, pool.size)
        assertNull(pool[page()])
        pool.close()
    }

    private fun pool(maximum: Int) = TerrainRegionPool(extent, maximum) { key ->
        val device = Device(deviceId, 16, 12)
        if (failNextUpload) {
            device.failure = IllegalStateException("injected upload failure")
            failNextUpload = false
        }
        Shard(TerrainRegionStorage(key, extent, device, completion)).also(created::add)
    }

    private class Shard(override val storage: TerrainRegionStorage) : TerrainRegionShard {
        var closes = 0
        override fun close() { closes++ }
    }

    private fun page(x: Long = 0L) = TerrainPageKey(TerrainDomain.NEAR, 0, x, 0L, 0L, 7L)

    private fun artifact(
        revision: Long,
        page: TerrainPageKey = page(),
        vertexBytes: Int = 8,
        indexBytes: Int = 6,
        layoutGeneration: Long = 4L,
    ) = TerrainMeshArtifact(
        identity = TerrainBuildIdentity(
            page = page,
            requestRevision = revision,
            capturedModelRevision = revision,
            providerGeneration = 1L,
            layoutGeneration = layoutGeneration,
            materialGeneration = 5L,
            coverageGeneration = 1L,
            prioritySequence = revision,
        ),
        streams = listOf(
            TerrainArtifactStream(
                partitionId = "opaque:unassigned",
                material = material,
                vertexStrideBytes = 4,
                vertexBytes = ByteArray(vertexBytes) { it.toByte() },
                indexElementBytes = 2,
                indexBytes = ByteArray(indexBytes) { (it + 32).toByte() },
            ),
        ),
        bounds = null,
        connectivityBits = 0L,
    )

    private class Completion(override val deviceRuntime: TerrainDeviceRuntimeId) : TerrainSubmissionCompletion {
        val states = HashMap<TerrainSubmissionSerial, TerrainSubmissionState>()
        var stateObserver: (() -> Unit)? = null

        override fun state(serial: TerrainSubmissionSerial): TerrainSubmissionState {
            stateObserver?.invoke()
            return states[serial] ?: TerrainSubmissionState.PENDING
        }
    }

    private class Device(
        override val deviceRuntime: TerrainDeviceRuntimeId,
        override val vertexCapacityBytes: Int,
        override val indexCapacityBytes: Int,
        override val layoutGeneration: Long = 4L,
    ) : TerrainRegionUploadDevice {
        var failure: RuntimeException? = null
        var lastPlan: TerrainUploadPlan? = null

        override fun upload(plan: TerrainUploadPlan) {
            failure?.also {
                failure = null
                throw it
            }
            lastPlan = plan
        }
    }
}
