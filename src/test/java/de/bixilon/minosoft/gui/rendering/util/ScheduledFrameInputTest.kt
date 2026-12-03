/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.util

import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScheduledFrameInputTest {
    private val owner = Any()

    @Test
    fun `press and release execute at their frames and freeze poses only after stable ticks`() {
        val queue = ScheduledFrameInputQueue()
        val calls = mutableListOf<Pair<KeyCodes, KeyChangeTypes>>()
        var pose = pose(1.0)
        val scheduled = queue.schedule(
            owner,
            4,
            10,
            pose,
            listOf(event(11, KeyChangeTypes.PRESS), event(13, KeyChangeTypes.RELEASE)),
            10,
        )

        queue.beforeFrame(owner, 4, 11, { pose }) { code, action -> calls += code to action }
        assertEquals(listOf(KeyCodes.KEY_W to KeyChangeTypes.PRESS), calls)
        assertEquals(listOf(KeyCodes.KEY_W), queue.inspect(scheduled.scheduleId, 4).pressedKeys)

        pose = pose(4.0)
        queue.beforeFrame(owner, 4, 13, { pose }) { code, action -> calls += code to action }
        assertEquals(ScheduledInputStatus.SETTLING, queue.inspect(scheduled.scheduleId, 4).status)
        queue.beforeFrame(owner, 4, 14, { pose }) { code, action -> calls += code to action }
        queue.beforeFrame(owner, 4, 15, { pose }) { code, action -> calls += code to action }
        queue.beforeFrame(owner, 4, 16, { pose }) { code, action -> calls += code to action }
        val complete = queue.inspect(scheduled.scheduleId, 4)
        assertEquals(ScheduledInputStatus.COMPLETE, complete.status)
        assertEquals(16L, complete.endFrame)
        assertEquals(1.0, complete.startPose.x)
        assertEquals(4.0, complete.endPose?.x)
        assertFalse(complete.late)
        assertTrue(complete.pressedKeys.isEmpty())
    }

    @Test
    fun `cancel balances a pressed key and closes connection ownership`() {
        val queue = ScheduledFrameInputQueue()
        val calls = mutableListOf<Pair<KeyCodes, KeyChangeTypes>>()
        val scheduled = queue.schedule(
            owner,
            5,
            20,
            pose(2.0),
            listOf(event(21, KeyChangeTypes.PRESS), event(30, KeyChangeTypes.RELEASE)),
            10,
        )
        var ownershipClosed = false
        queue.attachConnectionOwnership(scheduled.scheduleId, AutoCloseable { ownershipClosed = true })
        queue.beforeFrame(owner, 5, 21, { pose(2.0) }) { code, action -> calls += code to action }

        val cancelled = queue.cancel(scheduled.scheduleId, 5, 22, { pose(3.0) }) { code, action -> calls += code to action }

        assertEquals(
            listOf(
                KeyCodes.KEY_W to KeyChangeTypes.PRESS,
                KeyCodes.KEY_W to KeyChangeTypes.RELEASE,
            ),
            calls,
        )
        assertEquals(ScheduledInputStatus.CANCELLED, cancelled.status)
        assertEquals(22L, cancelled.endFrame)
        assertEquals(3.0, cancelled.endPose?.x)
        assertTrue(cancelled.pressedKeys.isEmpty())
        assertTrue(ownershipClosed)
    }

    @Test
    fun `late execution is explicit and disconnect-equivalent owner cleanup releases keys`() {
        val queue = ScheduledFrameInputQueue()
        val calls = mutableListOf<Pair<KeyCodes, KeyChangeTypes>>()
        val scheduled = queue.schedule(
            owner,
            6,
            40,
            pose(4.0),
            listOf(event(41, KeyChangeTypes.PRESS), event(50, KeyChangeTypes.RELEASE)),
            10,
        )
        queue.beforeFrame(owner, 6, 43, { pose(4.0) }) { code, action -> calls += code to action }
        assertTrue(queue.inspect(scheduled.scheduleId, 6).late)

        queue.cancelOwner(owner, 44, { pose(5.0) }) { code, action -> calls += code to action }

        assertEquals(KeyCodes.KEY_W to KeyChangeTypes.RELEASE, calls.last())
        assertEquals(ScheduledInputStatus.CANCELLED, queue.inspect(scheduled.scheduleId, 6).status)
    }

    @Test
    fun `new render owner cancels old generation and balances its key`() {
        val queue = ScheduledFrameInputQueue()
        val calls = mutableListOf<Pair<KeyCodes, KeyChangeTypes>>()
        val scheduled = queue.schedule(
            owner, 6, 40, pose(4.0),
            listOf(event(41, KeyChangeTypes.PRESS), event(50, KeyChangeTypes.RELEASE)), 10,
        )
        queue.beforeFrame(owner, 6, 41, { pose(4.0) }) { code, action -> calls += code to action }
        queue.beforeFrame(Any(), 7, 42, { pose(5.0) }) { code, action -> calls += code to action }

        assertEquals(KeyCodes.KEY_W to KeyChangeTypes.RELEASE, calls.last())
        assertEquals(ScheduledInputStatus.CANCELLED, queue.inspect(scheduled.scheduleId, 6).status)
    }

    @Test
    fun `unbalanced unordered repeated and oversized schedules reject before input`() {
        val queue = ScheduledFrameInputQueue()
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(owner, 1, 0, pose(0.0), listOf(event(1, KeyChangeTypes.PRESS)), 1)
        }
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(
                owner,
                1,
                0,
                pose(0.0),
                listOf(event(2, KeyChangeTypes.PRESS), event(1, KeyChangeTypes.RELEASE)),
                1,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(
                owner,
                1,
                0,
                pose(0.0),
                listOf(event(1, KeyChangeTypes.PRESS), event(2, KeyChangeTypes.PRESS), event(3, KeyChangeTypes.RELEASE)),
                1,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(owner, 1, 0, pose(0.0), List(258) { index ->
                event((index + 1).toLong(), if (index % 2 == 0) KeyChangeTypes.PRESS else KeyChangeTypes.RELEASE)
            }, 1)
        }
    }

    @Test
    fun `settle requires stable motion across distinct ticks and external input makes pose uncertain`() {
        val queue = ScheduledFrameInputQueue()
        var revision = 7L
        var pose = pose(1.0)
        var tick = 0L
        var motionSettled = false
        val scheduled = queue.schedule(
            owner, 1, 0, pose,
            listOf(event(1, KeyChangeTypes.PRESS), event(2, KeyChangeTypes.RELEASE)),
            expireAfterFrames = 10, settleFrames = 3, inputRevision = revision,
        )
        tick = 1L
        queue.beforeFrame(owner, 1, 1, { pose }, { revision }, settlementTick = { tick }, motionSettled = { motionSettled }) { _, _ -> }
        tick = 2L
        queue.beforeFrame(owner, 1, 2, { pose }, { revision }, settlementTick = { tick }, motionSettled = { motionSettled }) { _, _ -> }
        assertEquals(ScheduledInputStatus.SETTLING, queue.inspect(scheduled.scheduleId, 1).status)
        pose = pose(5.0)
        tick = 3L
        queue.beforeFrame(owner, 1, 5, { pose }, { revision }, settlementTick = { tick }, motionSettled = { motionSettled }) { _, _ -> }
        assertEquals(ScheduledInputStatus.SETTLING, queue.inspect(scheduled.scheduleId, 1).status)
        motionSettled = true
        queue.beforeFrame(owner, 1, 6, { pose }, { revision }, settlementTick = { tick }, motionSettled = { motionSettled }) { _, _ -> }
        assertEquals(0, queue.inspect(scheduled.scheduleId, 1).settledTicks, "render frames within one world tick must not count")
        repeat(3) {
            tick++
            queue.beforeFrame(owner, 1, 7L + it, { pose }, { revision }, settlementTick = { tick }, motionSettled = { motionSettled }) { _, _ -> }
        }
        val complete = queue.inspect(scheduled.scheduleId, 1)
        assertEquals(ScheduledInputStatus.COMPLETE, complete.status)
        assertEquals(2L, complete.releaseFrame)
        assertEquals(9L, complete.endFrame)
        assertEquals(5.0, complete.endPose?.x)
        assertEquals(ScheduledFrameInputQueue.REQUIRED_SETTLED_TICKS, complete.settledTicks)
        assertTrue(complete.poseCertain)

        val conflicted = queue.schedule(
            owner, 1, 6, pose,
            listOf(event(7, KeyChangeTypes.PRESS), event(8, KeyChangeTypes.RELEASE)),
            expireAfterFrames = 10, settleFrames = 3, inputRevision = revision,
        )
        queue.beforeFrame(owner, 1, 7, { pose }, { revision }) { _, _ -> }
        revision++
        queue.beforeFrame(owner, 1, 8, { pose }, { revision }) { _, _ -> }
        val conflict = queue.inspect(conflicted.scheduleId, 1)
        assertEquals(ScheduledInputStatus.CONFLICTED, conflict.status)
        assertEquals(null, conflict.endPose)
        assertFalse(conflict.poseCertain)
    }

    @Test
    fun `exclusive schedule rejects a physically held key and conflict does not release transferred ownership`() {
        val queue = ScheduledFrameInputQueue()
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(owner, 1, 0, pose(0.0), listOf(event(1, KeyChangeTypes.PRESS), event(2, KeyChangeTypes.RELEASE)), 2,
                isPhysicallyPressed = { true })
        }
        var revision = 0L
        var physicalW = false
        val calls = mutableListOf<Pair<KeyCodes, KeyChangeTypes>>()
        val scheduled = queue.schedule(
            owner, 1, 0, pose(0.0), listOf(event(1, KeyChangeTypes.PRESS), event(3, KeyChangeTypes.RELEASE)), 4,
            inputRevision = revision,
        )
        assertFailsWith<IllegalArgumentException> {
            queue.schedule(owner, 1, 0, pose(0.0), listOf(event(1, KeyChangeTypes.PRESS), event(2, KeyChangeTypes.RELEASE)), 2)
        }
        queue.beforeFrame(owner, 1, 1, { pose(0.0) }, { revision }, { physicalW }) { code, action -> calls += code to action }
        physicalW = true
        revision++
        queue.beforeFrame(owner, 1, 2, { pose(0.0) }, { revision }, { physicalW }) { code, action -> calls += code to action }
        assertEquals(ScheduledInputStatus.CONFLICTED, queue.inspect(scheduled.scheduleId, 1).status)
        assertEquals(listOf(KeyCodes.KEY_W to KeyChangeTypes.PRESS), calls)
    }

    private fun event(frame: Long, action: KeyChangeTypes) = ScheduledKeyEventRequest(frame, KeyCodes.KEY_W, action)

    private fun pose(x: Double) = ScheduledPlayerPose("minecraft:overworld", x, 64.0, 2.0, 90.0f, 0.0f)
}
