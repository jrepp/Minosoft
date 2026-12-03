/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.util

import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.gui.rendering.system.window.KeyChangeTypes
import java.util.UUID

internal object ScheduledInputOrigin {
    private val depth = ThreadLocal.withInitial { 0 }
    val owned: Boolean get() = depth.get() != 0
    fun <T> runOwned(block: () -> T): T {
        depth.set(depth.get() + 1)
        return try { block() } finally { depth.set(depth.get() - 1) }
    }
}

internal data class ScheduledPlayerPose(
    val dimension: String?, val x: Double, val y: Double, val z: Double, val yaw: Float, val pitch: Float,
)
internal data class ScheduledKeyEventRequest(val requestedFrame: Long, val code: KeyCodes, val action: KeyChangeTypes)
internal data class ScheduledKeyEventSnapshot(
    val index: Int, val requestedFrame: Long, val executedFrame: Long?, val code: KeyCodes,
    val action: KeyChangeTypes, val late: Boolean,
)
internal enum class ScheduledInputStatus(val wireName: String) {
    SCHEDULED("scheduled"), RUNNING("running"), SETTLING("settling"), COMPLETE("complete"),
    CONFLICTED("conflicted"), CANCELLED("cancelled"), DROPPED("dropped"), FAILED("failed"),
}
internal data class ScheduledInputSnapshot(
    val scheduleId: String, val generation: Int, val submittedFrame: Long, val deadlineFrame: Long,
    val status: ScheduledInputStatus, val startPose: ScheduledPlayerPose, val endPose: ScheduledPlayerPose?,
    val releaseFrame: Long?, val endFrame: Long?, val settleFrames: Int, val poseCertain: Boolean,
    val settledTicks: Int, val late: Boolean, val pressedKeys: List<KeyCodes>,
    val events: List<ScheduledKeyEventSnapshot>, val failure: String?,
)

/** Bounded, exclusive key ownership applied before frame input/camera work. */
internal class ScheduledFrameInputQueue {
    private data class Event(
        val index: Int, val requestedFrame: Long, val code: KeyCodes, val action: KeyChangeTypes,
        var executedFrame: Long? = null,
    )
    private data class Schedule(
        val id: String, val owner: Any, val generation: Int, val submittedFrame: Long, val deadlineFrame: Long,
        val startPose: ScheduledPlayerPose, val settleFrames: Int, val initialInputRevision: Long,
        val events: List<Event>, var status: ScheduledInputStatus = ScheduledInputStatus.SCHEDULED,
        var endPose: ScheduledPlayerPose? = null, var releaseFrame: Long? = null, var endFrame: Long? = null,
        var failure: String? = null, var connectionOwnership: AutoCloseable? = null,
        var settlementTick: Long? = null, var settlementPose: ScheduledPlayerPose? = null, var settledTicks: Int = 0,
        val pressedKeys: MutableSet<KeyCodes> = linkedSetOf(),
    )
    private val schedules = linkedMapOf<String, Schedule>()

    @Synchronized
    fun schedule(
        owner: Any, generation: Int, submittedFrame: Long, startPose: ScheduledPlayerPose,
        requests: List<ScheduledKeyEventRequest>, expireAfterFrames: Long, settleFrames: Int = 0,
        inputRevision: Long = 0L, isPhysicallyPressed: (KeyCodes) -> Boolean = { false },
    ): ScheduledInputSnapshot {
        require(requests.isNotEmpty()) { "events must not be empty" }
        require(requests.size <= MAX_EVENTS_PER_SCHEDULE) { "too many scheduled input events" }
        require(expireAfterFrames in 1L..MAX_EXPIRE_AFTER_FRAMES) { "expireAfterFrames is out of range" }
        require(settleFrames in 0..MAX_SETTLE_FRAMES) { "settleFrames is out of range" }
        pruneFinal()
        require(schedules.values.none { it.status !in FINAL }) { "another input schedule is active" }
        require(requests.mapTo(linkedSetOf(), ScheduledKeyEventRequest::code).none(isPhysicallyPressed)) {
            "a scheduled key is already physically pressed"
        }
        var previousFrame = submittedFrame
        val pressed = mutableSetOf<KeyCodes>()
        requests.forEach { request ->
            require(request.requestedFrame > submittedFrame) { "input frame must be later than the submission frame" }
            require(request.requestedFrame <= Math.addExact(submittedFrame, MAX_EVENT_DELAY_FRAMES)) {
                "input frame is too far in the future"
            }
            require(request.requestedFrame >= previousFrame) { "input events must be ordered by frame" }
            require(request.action != KeyChangeTypes.REPEAT) { "scheduled input accepts only press and release" }
            when (request.action) {
                KeyChangeTypes.PRESS -> require(pressed.add(request.code)) { "key ${request.code} is pressed twice" }
                KeyChangeTypes.RELEASE -> require(pressed.remove(request.code)) { "key ${request.code} is released without a press" }
                KeyChangeTypes.REPEAT -> Unit
            }
            previousFrame = request.requestedFrame
        }
        require(pressed.isEmpty()) { "every scheduled key press must have a matching release" }
        val lastRelease = requests.last().requestedFrame
        val schedule = Schedule(
            UUID.randomUUID().toString(), owner, generation, submittedFrame,
            Math.addExact(Math.addExact(lastRelease, settleFrames.toLong()), expireAfterFrames), startPose,
            settleFrames, inputRevision,
            requests.mapIndexed { index, request -> Event(index, request.requestedFrame, request.code, request.action) },
        )
        schedules[schedule.id] = schedule
        return snapshot(schedule)
    }

    @Synchronized
    fun attachConnectionOwnership(scheduleId: String, ownership: AutoCloseable) {
        val schedule = schedules[scheduleId] ?: run { ownership.close(); throw NoSuchElementException("unknown input schedule") }
        check(schedule.connectionOwnership == null) { "input schedule already has connection ownership" }
        if (schedule.status in FINAL) ownership.close() else schedule.connectionOwnership = ownership
    }

    fun beforeFrame(
        owner: Any, generation: Int, frame: Long, pose: () -> ScheduledPlayerPose,
        inputRevision: () -> Long = { 0L }, isPhysicallyPressed: (KeyCodes) -> Boolean = { false },
        settlementTick: () -> Long = { frame }, motionSettled: () -> Boolean = { true },
        sink: (KeyCodes, KeyChangeTypes) -> Unit,
    ) {
        val active = synchronized(this) { schedules.values.firstOrNull { it.status !in FINAL } } ?: return
        if (active.owner !== owner || active.generation != generation) {
            cancel(active, ScheduledInputStatus.CANCELLED, frame, pose, isPhysicallyPressed, sink, "render generation changed")
        } else {
            execute(active, frame, pose, inputRevision, isPhysicallyPressed, settlementTick, motionSettled, sink)
        }
    }

    @Synchronized fun inspect(scheduleId: String, generation: Int): ScheduledInputSnapshot {
        val schedule = schedules[scheduleId] ?: throw NoSuchElementException("unknown input schedule")
        require(schedule.generation == generation) { "input schedule belongs to another generation" }
        return snapshot(schedule)
    }

    @Synchronized fun hasActive(): Boolean = schedules.values.any { it.status !in FINAL }

    fun cancel(
        scheduleId: String, generation: Int, frame: Long, pose: () -> ScheduledPlayerPose,
        isPhysicallyPressed: (KeyCodes) -> Boolean = { false }, sink: (KeyCodes, KeyChangeTypes) -> Unit,
    ): ScheduledInputSnapshot {
        val schedule = synchronized(this) { schedules[scheduleId] ?: throw NoSuchElementException("unknown input schedule") }
        require(schedule.generation == generation) { "input schedule belongs to another generation" }
        cancel(schedule, ScheduledInputStatus.CANCELLED, frame, pose, isPhysicallyPressed, sink, null)
        return synchronized(this) { snapshot(schedule) }
    }

    fun cancelOwner(
        owner: Any, frame: Long, pose: () -> ScheduledPlayerPose,
        isPhysicallyPressed: (KeyCodes) -> Boolean = { false }, sink: (KeyCodes, KeyChangeTypes) -> Unit,
    ) {
        synchronized(this) { schedules.values.filter { it.owner === owner && it.status !in FINAL } }
            .forEach { cancel(it, ScheduledInputStatus.CANCELLED, frame, pose, isPhysicallyPressed, sink, null) }
    }

    private fun execute(
        schedule: Schedule, frame: Long, pose: () -> ScheduledPlayerPose, inputRevision: () -> Long,
        isPhysicallyPressed: (KeyCodes) -> Boolean, settlementTick: () -> Long,
        motionSettled: () -> Boolean, sink: (KeyCodes, KeyChangeTypes) -> Unit,
    ) {
        if (frame > schedule.deadlineFrame) {
            cancel(schedule, ScheduledInputStatus.DROPPED, frame, pose, isPhysicallyPressed, sink, "input deadline exceeded")
            return
        }
        if (inputRevision() != schedule.initialInputRevision) {
            cancel(schedule, ScheduledInputStatus.CONFLICTED, frame, pose, isPhysicallyPressed, sink, "external input changed during scheduled ownership")
            return
        }
        val due = synchronized(this) {
            if (schedule.status in FINAL) return
            schedule.events.filter { it.executedFrame == null && it.requestedFrame <= frame }
        }
        try {
            due.forEach { event ->
                sink(event.code, event.action)
                synchronized(this) {
                    event.executedFrame = frame
                    when (event.action) {
                        KeyChangeTypes.PRESS -> schedule.pressedKeys += event.code
                        KeyChangeTypes.RELEASE -> schedule.pressedKeys -= event.code
                        KeyChangeTypes.REPEAT -> Unit
                    }
                    schedule.status = ScheduledInputStatus.RUNNING
                }
            }
            synchronized(this) {
                if (schedule.events.all { it.executedFrame != null } && schedule.releaseFrame == null) {
                    check(schedule.pressedKeys.isEmpty()) { "completed input schedule retains pressed keys" }
                    schedule.releaseFrame = frame
                    schedule.status = ScheduledInputStatus.SETTLING
                    schedule.settlementTick = settlementTick()
                    schedule.settlementPose = pose()
                }
                val release = schedule.releaseFrame
                if (schedule.status == ScheduledInputStatus.SETTLING && release != null && frame >= release + schedule.settleFrames) {
                    updateSettlement(schedule, frame, pose, settlementTick, motionSettled)
                }
            }
        } catch (error: Throwable) {
            cancel(schedule, ScheduledInputStatus.FAILED, frame, pose, isPhysicallyPressed, sink, "${error::class.java.simpleName}: ${error.message}")
        }
    }

    private fun updateSettlement(
        schedule: Schedule,
        frame: Long,
        pose: () -> ScheduledPlayerPose,
        settlementTick: () -> Long,
        motionSettled: () -> Boolean,
    ) {
        val tick = settlementTick()
        if (tick == schedule.settlementTick) return
        val current = pose()
        val previous = schedule.settlementPose
        schedule.settledTicks = if (previous != null && motionSettled() && poseSettled(previous, current)) {
            schedule.settledTicks + 1
        } else {
            0
        }
        schedule.settlementTick = tick
        schedule.settlementPose = current
        if (schedule.settledTicks >= REQUIRED_SETTLED_TICKS) finish(schedule, frame, current)
    }

    private fun poseSettled(previous: ScheduledPlayerPose, current: ScheduledPlayerPose): Boolean {
        if (previous.dimension != current.dimension) return false
        val dx = current.x - previous.x
        val dy = current.y - previous.y
        val dz = current.z - previous.z
        return dx * dx + dy * dy + dz * dz <= SETTLED_POSITION_DELTA_SQUARED &&
            kotlin.math.abs(current.yaw - previous.yaw) <= SETTLED_ROTATION_DELTA &&
            kotlin.math.abs(current.pitch - previous.pitch) <= SETTLED_ROTATION_DELTA
    }

    private fun finish(schedule: Schedule, frame: Long, pose: ScheduledPlayerPose) {
        schedule.status = ScheduledInputStatus.COMPLETE
        schedule.endFrame = frame
        schedule.endPose = pose
        closeOwnership(schedule)
    }

    private fun cancel(
        schedule: Schedule, status: ScheduledInputStatus, frame: Long, pose: () -> ScheduledPlayerPose,
        isPhysicallyPressed: (KeyCodes) -> Boolean, sink: (KeyCodes, KeyChangeTypes) -> Unit, failure: String?,
    ) {
        val releases = synchronized(this) {
            if (schedule.status in FINAL) return
            schedule.pressedKeys.sortedBy { it.ordinal }.also { schedule.pressedKeys.clear() }
        }
        var releaseFailure: Throwable? = null
        releases.filterNot(isPhysicallyPressed).forEach { code ->
            runCatching { sink(code, KeyChangeTypes.RELEASE) }
                .onFailure { releaseFailure?.addSuppressed(it) ?: run { releaseFailure = it } }
        }
        synchronized(this) {
            schedule.status = if (releaseFailure == null) status else ScheduledInputStatus.FAILED
            schedule.endFrame = frame
            schedule.endPose = if (status == ScheduledInputStatus.CONFLICTED) null else pose()
            schedule.failure = failure ?: releaseFailure?.let { "${it::class.java.simpleName}: ${it.message}" }
            closeOwnership(schedule)
        }
    }

    private fun closeOwnership(schedule: Schedule) {
        runCatching { schedule.connectionOwnership?.close() }
        schedule.connectionOwnership = null
    }
    private fun pruneFinal() {
        val iterator = schedules.iterator()
        while (iterator.hasNext() && schedules.size >= MAX_SCHEDULES) if (iterator.next().value.status in FINAL) iterator.remove()
    }
    private fun snapshot(schedule: Schedule) = ScheduledInputSnapshot(
        schedule.id, schedule.generation, schedule.submittedFrame, schedule.deadlineFrame, schedule.status,
        schedule.startPose, schedule.endPose, schedule.releaseFrame, schedule.endFrame, schedule.settleFrames,
        schedule.status == ScheduledInputStatus.COMPLETE,
        schedule.settledTicks,
        schedule.events.any { it.executedFrame?.let { frame -> frame > it.requestedFrame } == true },
        schedule.pressedKeys.sortedBy { it.ordinal },
        schedule.events.map { ScheduledKeyEventSnapshot(it.index, it.requestedFrame, it.executedFrame, it.code, it.action, it.executedFrame?.let { frame -> frame > it.requestedFrame } ?: false) },
        schedule.failure,
    )

    companion object {
        const val MAX_EVENTS_PER_SCHEDULE = 256
        const val MAX_SCHEDULES = 16
        const val MAX_SETTLE_FRAMES = 120
        const val MAX_EVENT_DELAY_FRAMES = 3_600L
        const val MAX_EXPIRE_AFTER_FRAMES = 3_600L
        const val DEFAULT_EXPIRE_AFTER_FRAMES = 1_200L
        const val REQUIRED_SETTLED_TICKS = 3
        const val SETTLED_VELOCITY_SQUARED = 1.0E-6
        private const val SETTLED_POSITION_DELTA_SQUARED = 1.0E-6
        private const val SETTLED_ROTATION_DELTA = 0.001f
        private val FINAL = setOf(
            ScheduledInputStatus.COMPLETE, ScheduledInputStatus.CONFLICTED, ScheduledInputStatus.CANCELLED,
            ScheduledInputStatus.DROPPED, ScheduledInputStatus.FAILED,
        )
    }
}
