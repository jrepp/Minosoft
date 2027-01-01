/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.util

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGB8Buffer
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScheduledRenderCaptureTest {
    private val owner = Any()
    private val direct = Executor(Runnable::run)

    @Test
    fun `copy occurs at the target and readback plus encoding occur later`() {
        val transfer = FakeTransfer(buffer())
        val queue = ScheduledRenderCaptureQueue(encode = { byteArrayOf(4, 5, 6) }, executor = direct)
        val scheduled = queue.schedule(owner, 7, 10, 8, 8, "pbo_fence", listOf(target(11)), 10)

        queue.afterDraw(owner, 7, 10, { transfer }, ::frameState)
        assertEquals(ScheduledCaptureStatus.SCHEDULED, queue.collect(scheduled.scheduleId, 7).snapshot.targets.single().status)

        queue.afterDraw(owner, 7, 11, { transfer }, ::frameState)
        var target = queue.collect(scheduled.scheduleId, 7).snapshot.targets.single()
        assertEquals(11L, target.copiedFrame)
        assertEquals(ScheduledCaptureStatus.COPY_PENDING, target.status)
        assertFalse(target.late)

        queue.afterDraw(owner, 7, 12, { error("must not copy twice") }, ::frameState)
        val collected = queue.collect(scheduled.scheduleId, 7, 0)
        val selected = requireNotNull(collected.target)
        assertContentEquals(byteArrayOf(4, 5, 6), collected.bytes)
        assertEquals(ScheduledCaptureStatus.READY, selected.status)
        assertEquals(12L, selected.readbackFrame)
        assertTrue(requireNotNull(selected.copyNanos) >= 0L)
        assertTrue(requireNotNull(selected.readbackNanos) >= 0L)
        assertTrue(requireNotNull(selected.encodingNanos) >= 0L)
        assertTrue(selected.ready)
        assertTrue(selected.hasAttachment)
        assertEquals(0L, queue.reservedBytes())
        target = queue.collect(scheduled.scheduleId, 7).snapshot.targets.single()
        assertEquals(ScheduledCaptureStatus.COLLECTED, target.status)
    }

    @Test
    fun `copy throttling reports late without changing ready attachment status`() {
        val queue = ScheduledRenderCaptureQueue(encode = { byteArrayOf(1) }, executor = direct, maxCopiesPerFrame = 1)
        val scheduled = queue.schedule(owner, 1, 10, 8, 8, "pbo_fence", listOf(target(11), target(11)), 10)

        queue.afterDraw(owner, 1, 11, { FakeTransfer(buffer()) }, ::frameState)
        queue.afterDraw(owner, 1, 12, { FakeTransfer(buffer()) }, ::frameState)
        queue.afterDraw(owner, 1, 13, { error("must not issue another copy") }, ::frameState)

        val targets = queue.collect(scheduled.scheduleId, 1).snapshot.targets
        assertEquals(ScheduledCaptureStatus.READY, targets[0].status)
        assertFalse(targets[0].late)
        assertEquals(ScheduledCaptureStatus.READY, targets[1].status)
        assertTrue(targets[1].late)
        assertEquals(12L, targets[1].copiedFrame)
    }

    @Test
    fun `cancel closes pending transfer and releases reserved bytes`() {
        val transfer = FakeTransfer(null)
        val queue = ScheduledRenderCaptureQueue(executor = direct)
        val scheduled = queue.schedule(owner, 2, 20, 8, 8, "pbo_fence", listOf(target(21)), 10)
        queue.afterDraw(owner, 2, 21, { transfer }, ::frameState)

        val cancelled = queue.cancel(scheduled.scheduleId, 2)

        assertEquals(ScheduledCaptureStatus.CANCELLED, cancelled.targets.single().status)
        assertTrue(transfer.closed)
        assertEquals(0L, queue.reservedBytes())
    }

    @Test
    fun `a new render owner cancels and closes an old generation transfer`() {
        val transfer = FakeTransfer(null)
        val queue = ScheduledRenderCaptureQueue(executor = direct)
        val scheduled = queue.schedule(owner, 2, 20, 8, 8, "pbo_fence", listOf(target(21)), 10)
        queue.afterDraw(owner, 2, 21, { transfer }, ::frameState)

        queue.afterDraw(Any(), 3, 22, { error("retired generation must not copy") }, ::frameState)

        assertTrue(transfer.closed)
        assertEquals(ScheduledCaptureStatus.CANCELLED, queue.collect(scheduled.scheduleId, 2).snapshot.targets.single().status)
        assertEquals(0L, queue.reservedBytes())
    }

    @Test
    fun `deadline drops an unsignalled transfer and bounds release`() {
        val transfer = FakeTransfer(null)
        val queue = ScheduledRenderCaptureQueue(executor = direct)
        val scheduled = queue.schedule(owner, 3, 30, 8, 8, "pbo_fence", listOf(target(31)), 1)
        queue.afterDraw(owner, 3, 31, { transfer }, ::frameState)
        queue.afterDraw(owner, 3, 32, { error("must not copy twice") }, ::frameState)
        queue.afterDraw(owner, 3, 33, { error("expired target must not copy") }, ::frameState)

        val dropped = queue.collect(scheduled.scheduleId, 3).snapshot.targets.single()
        assertEquals(ScheduledCaptureStatus.DROPPED, dropped.status)
        assertTrue(transfer.closed)
        assertEquals(0L, queue.reservedBytes())
    }

    @Test
    fun `target count pixel count and aggregate bytes are bounded`() {
        val queue = ScheduledRenderCaptureQueue(executor = direct)
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(owner, 1, 0, 8, 8, "test", List(17) { target(1) }, 1)
        }
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(
                owner,
                1,
                0,
                4097,
                1024,
                "test",
                listOf(ScheduledCaptureTargetRequest(1, ScheduledCaptureRegion(0, 0, 4097, 1024))),
                1,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(
                owner,
                1,
                0,
                4096,
                1024,
                "test",
                List(6) { ScheduledCaptureTargetRequest(1, ScheduledCaptureRegion(0, 0, 4096, 1024)) },
                1,
            )
        }
    }

    @Test
    fun `semantic target copies only at its named boundary and keeps source metadata`() {
        val queue = ScheduledRenderCaptureQueue(encode = { byteArrayOf(9) }, executor = direct)
        val requested = ScheduledCaptureTargetRequest(
            11,
            ScheduledCaptureRegion(0, 0, 2, 2),
            ScheduledCaptureSemantic.PRE_HAND_DEPTH,
        )
        val scheduled = queue.schedule(owner, 1, 10, 8, 8, "pbo_fence", listOf(requested), 10)
        queue.afterDraw(owner, 1, 11, { error("framebuffer boundary must not copy a semantic target") }, ::frameState)
        assertEquals(ScheduledCaptureStatus.SCHEDULED, queue.collect(scheduled.scheduleId, 1).snapshot.targets.single().status)
        queue.captureBoundary(owner, 1, 11, ScheduledCaptureSemantic.PRE_HAND_DEPTH, {
            object : ScheduledCaptureTransfer {
                override val source = "iris:depthtex2"
                override val pixelTransform = "depth_float_to_grayscale8"
                override val depthMin = 0.25f
                override val depthMax = 1.0f
                override val depthNonFiniteCount = 1
                override val depthSamples = listOf(ScheduledDepthSample(1, 0, 0.75f))
                override fun poll() = buffer()
                override fun close() = Unit
            }
        }, ::frameState)
        queue.afterDraw(owner, 1, 12, { error("must not copy") }, ::frameState)
        val target = queue.collect(scheduled.scheduleId, 1).snapshot.targets.single()
        assertEquals(ScheduledCaptureStatus.READY, target.status)
        assertEquals(ScheduledCaptureSemantic.PRE_HAND_DEPTH, target.semantic)
        assertEquals("iris:depthtex2", target.source)
        assertEquals("depth_float_to_grayscale8", target.pixelTransform)
        assertEquals(0.25f, target.depthMin)
        assertEquals(1.0f, target.depthMax)
        assertEquals(1, target.depthNonFiniteCount)
        assertEquals(listOf(ScheduledDepthSample(1, 0, 0.75f)), target.depthSamples)
    }

    @Test
    fun `semantic capture dimensions are independently bounded`() {
        val queue = ScheduledRenderCaptureQueue(executor = direct)
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(
                owner, 1, 0, 512, 8, "test",
                listOf(ScheduledCaptureTargetRequest(1, ScheduledCaptureRegion(0, 0, 257, 8), ScheduledCaptureSemantic.HISTORY)),
                1,
            )
        }
    }

    @Test
    fun `independent oracle is sampled at copy boundary and retained through deferred readback`() {
        var oracleCalls = 0
        val evidence = de.bixilon.minosoft.gui.rendering.probe.SceneProbeCaptureEvidence(
            "native_shared_pre_hand", 8, 8, List(16) { 0f },
            de.bixilon.minosoft.gui.rendering.probe.ProbeVector.ZERO, emptyList())
        val queue = ScheduledRenderCaptureQueue(encode = { byteArrayOf(1) }, executor = direct,
            captureEvidence = { actualOwner, region, semantic ->
                assertTrue(actualOwner === owner)
                assertEquals(2, region.width)
                assertEquals(ScheduledCaptureSemantic.FRAMEBUFFER, semantic)
                oracleCalls++
                evidence
            })
        val schedule = queue.schedule(owner, 1, 10, 8, 8, "pbo_fence", listOf(target(11)), 10)
        queue.afterDraw(owner, 1, 10, { error("early copy") }, ::frameState)
        assertEquals(0, oracleCalls)
        queue.afterDraw(owner, 1, 11, { FakeTransfer(buffer()) }, ::frameState)
        queue.afterDraw(owner, 1, 12, { error("duplicate copy") }, ::frameState)
        assertEquals(1, oracleCalls)
        assertEquals(evidence, queue.collect(schedule.scheduleId, 1).snapshot.targets.single().frameState?.sceneProbe)
    }

    private fun target(frame: Long) = ScheduledCaptureTargetRequest(frame, ScheduledCaptureRegion(0, 0, 2, 2))

    private fun buffer() = RGB8Buffer(Vec2i(2, 2), ByteArray(12) { it.toByte() })

    private fun frameState() = ScheduledRenderFrameState(
        dimension = "minecraft:overworld",
        playerX = 1.0,
        playerY = 2.0,
        playerZ = 3.0,
        yaw = 4.0f,
        pitch = 5.0f,
        eyeX = 1.0,
        eyeY = 3.6,
        eyeZ = 3.0,
        renderOriginX = 0,
        renderOriginY = 0,
        renderOriginZ = 0,
        worldTime = 6_000,
        worldAge = 24_000,
        shaderGeneration = 2,
        shaderFingerprint = "a".repeat(64),
        nativeOwnershipRevision = 7,
        nearStorageRevision = 8,
        nearPublicationRevision = 9,
        distantSourceRevision = 10,
        distantPublicationRevision = 11,
        distantCoverageRevision = 12,
    )

    private class FakeTransfer(private var result: RGB8Buffer?) : ScheduledCaptureTransfer {
        var closed = false
        override fun poll() = result.also { result = null }
        override fun close() { closed = true }
    }
}
