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

import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool

internal data class ScheduledCaptureRegion(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    val pixels: Long get() = Math.multiplyExact(width.toLong(), height.toLong())
    /** Worst-case raw transfer storage (RGBA8 or one float depth component). */
    val rawBytes: Long get() = Math.multiplyExact(pixels, 4L)

    fun validate(framebufferWidth: Int, framebufferHeight: Int) {
        require(x >= 0 && y >= 0 && width > 0 && height > 0) { "capture region must have a non-negative origin and positive size" }
        require(x.toLong() + width <= framebufferWidth && y.toLong() + height <= framebufferHeight) {
            "capture region exceeds the framebuffer"
        }
        require(pixels <= ScheduledRenderCaptureQueue.MAX_TARGET_PIXELS) {
            "capture region exceeds ${ScheduledRenderCaptureQueue.MAX_TARGET_PIXELS} pixels"
        }
    }
}

internal enum class ScheduledCaptureSemantic(val wireName: String) {
    FRAMEBUFFER("framebuffer"),
    CURRENT_COLOR("current_color"),
    CURRENT_DEPTH("current_depth"),
    PRE_HAND_DEPTH("pre_hand_depth"),
    DISTANT_DEPTH("distant_depth"),
    HAND_MARKER("hand_marker"),
    HISTORY("history");

    companion object {
        fun parse(value: String): ScheduledCaptureSemantic = entries.firstOrNull { it.wireName == value }
            ?: throw IllegalArgumentException("unsupported capture semantic: $value")
    }
}

internal data class ScheduledCaptureTargetRequest(
    val requestedFrame: Long,
    val region: ScheduledCaptureRegion,
    val semantic: ScheduledCaptureSemantic = ScheduledCaptureSemantic.FRAMEBUFFER,
)

internal data class ScheduledDepthSample(val x: Int, val y: Int, val value: Float)

internal data class ScheduledRenderFrameState(
    val dimension: String?,
    val playerX: Double,
    val playerY: Double,
    val playerZ: Double,
    val yaw: Float,
    val pitch: Float,
    val eyeX: Double,
    val eyeY: Double,
    val eyeZ: Double,
    val renderOriginX: Int,
    val renderOriginY: Int,
    val renderOriginZ: Int,
    val worldTime: Int,
    val worldAge: Long,
    val shaderGeneration: Long,
    val shaderFingerprint: String?,
    val nativeOwnershipRevision: Long?,
    val nearStorageRevision: Long?,
    val nearPublicationRevision: Long?,
    val distantSourceRevision: Long?,
    val distantPublicationRevision: Long?,
    val distantCoverageRevision: Long?,
    val sceneProbe: de.bixilon.minosoft.gui.rendering.probe.SceneProbeCaptureEvidence? = null,
)

internal enum class ScheduledCaptureStatus(val wireName: String) {
    SCHEDULED("scheduled"),
    COPY_PENDING("copy_pending"),
    ENCODING("encoding"),
    READY("ready"),
    COLLECTED("collected"),
    DROPPED("dropped"),
    CANCELLED("cancelled"),
    FAILED("failed"),
}

internal data class ScheduledCaptureTargetSnapshot(
    val index: Int,
    val requestedFrame: Long,
    val copiedFrame: Long?,
    val readbackFrame: Long?,
    val copyNanos: Long?,
    val readbackNanos: Long?,
    val encodingNanos: Long?,
    val status: ScheduledCaptureStatus,
    val late: Boolean,
    val ready: Boolean,
    val hasAttachment: Boolean,
    val region: ScheduledCaptureRegion,
    val semantic: ScheduledCaptureSemantic,
    val source: String?,
    val pixelTransform: String?,
    val depthMin: Float?,
    val depthMax: Float?,
    val depthNonFiniteCount: Int,
    val depthSamples: List<ScheduledDepthSample>,
    val capturedAt: Instant?,
    val frameState: ScheduledRenderFrameState?,
    val failure: String?,
)

internal data class ScheduledCaptureSnapshot(
    val scheduleId: String,
    val generation: Int,
    val submittedFrame: Long,
    val deadlineFrame: Long,
    val backend: String,
    val targets: List<ScheduledCaptureTargetSnapshot>,
)

internal data class ScheduledCaptureCollection(
    val snapshot: ScheduledCaptureSnapshot,
    val target: ScheduledCaptureTargetSnapshot?,
    val bytes: ByteArray? = null,
    val suggestedFilename: String? = null,
)

internal interface ScheduledCaptureTransfer : AutoCloseable {
    val immediate: Boolean get() = false
    val source: String get() = "default_framebuffer"
    val pixelTransform: String get() = "rgb8"
    val depthMin: Float? get() = null
    val depthMax: Float? get() = null
    val depthNonFiniteCount: Int get() = 0
    val depthSamples: List<ScheduledDepthSample> get() = emptyList()

    /** null means that the GPU copy is still pending. */
    fun poll(): TextureBuffer?
}

internal fun interface ScheduledCaptureTransferFactory {
    fun copy(region: ScheduledCaptureRegion): ScheduledCaptureTransfer
}

/**
 * Bounded render-owned framebuffer capture state. Only [afterDraw] and [cancel]
 * touch transfers; [collect] is an observational/attachment handoff and never
 * initiates GPU work.
 */
internal class ScheduledRenderCaptureQueue(
    private val encode: (TextureBuffer) -> ByteArray = ScreenshotTaker::encodePng,
    private val executor: Executor = ForkJoinPool.commonPool(),
    private val maxCopiesPerFrame: Int = MAX_COPIES_PER_FRAME,
    private val captureEvidence: (Any, ScheduledCaptureRegion, ScheduledCaptureSemantic) -> de.bixilon.minosoft.gui.rendering.probe.SceneProbeCaptureEvidence? = { _, _, _ -> null },
) {
    private data class Target(
        val index: Int,
        val requestedFrame: Long,
        val region: ScheduledCaptureRegion,
        val semantic: ScheduledCaptureSemantic,
        val reservedBytes: Long,
        var status: ScheduledCaptureStatus = ScheduledCaptureStatus.SCHEDULED,
        var copiedFrame: Long? = null,
        var readbackFrame: Long? = null,
        var copyNanos: Long? = null,
        var readbackNanos: Long? = null,
        var encodingNanos: Long? = null,
        var capturedAt: Instant? = null,
        var frameState: ScheduledRenderFrameState? = null,
        var transfer: ScheduledCaptureTransfer? = null,
        var png: ByteArray? = null,
        var failure: String? = null,
        var source: String? = null,
        var pixelTransform: String? = null,
        var depthMin: Float? = null,
        var depthMax: Float? = null,
        var depthNonFiniteCount: Int = 0,
        var depthSamples: List<ScheduledDepthSample> = emptyList(),
        var released: Boolean = false,
    )

    private data class Schedule(
        val id: String,
        val owner: Any,
        val generation: Int,
        val submittedFrame: Long,
        val deadlineFrame: Long,
        val backend: String,
        val targets: List<Target>,
    )

    private val schedules = linkedMapOf<String, Schedule>()
    private var reservedBytes = 0L
    private var copyBudgetFrame = Long.MIN_VALUE
    private var copiesThisFrame = 0

    @Synchronized
    fun schedule(
        owner: Any,
        generation: Int,
        submittedFrame: Long,
        framebufferWidth: Int,
        framebufferHeight: Int,
        backend: String,
        requests: List<ScheduledCaptureTargetRequest>,
        expireAfterFrames: Long,
    ): ScheduledCaptureSnapshot {
        require(requests.isNotEmpty()) { "targets must not be empty" }
        require(requests.size <= MAX_TARGETS_PER_SCHEDULE) { "too many capture targets" }
        require(expireAfterFrames in 1L..MAX_EXPIRE_AFTER_FRAMES) { "expireAfterFrames is out of range" }
        pruneTerminalSchedules()
        require(schedules.size < MAX_SCHEDULES) { "too many capture schedules" }

        var requestedBytes = 0L
        requests.forEach { request ->
            require(request.requestedFrame > submittedFrame) { "target frame must be later than the submission frame" }
            require(request.requestedFrame <= Math.addExact(submittedFrame, MAX_TARGET_DELAY_FRAMES)) {
                "target frame is too far in the future"
            }
            request.region.validate(framebufferWidth, framebufferHeight)
            if (request.semantic != ScheduledCaptureSemantic.FRAMEBUFFER) {
                require(request.region.width <= MAX_SEMANTIC_DIMENSION && request.region.height <= MAX_SEMANTIC_DIMENSION) {
                    "semantic capture region exceeds ${MAX_SEMANTIC_DIMENSION}px per dimension"
                }
            }
            requestedBytes = Math.addExact(requestedBytes, reservation(request.region))
        }
        require(requestedBytes <= MAX_RESERVED_BYTES - reservedBytes) { "scheduled capture byte budget exceeded" }
        val lastFrame = requests.maxOf(ScheduledCaptureTargetRequest::requestedFrame)
        val deadlineFrame = Math.addExact(lastFrame, expireAfterFrames)
        val id = UUID.randomUUID().toString()
        val schedule = Schedule(
            id = id,
            owner = owner,
            generation = generation,
            submittedFrame = submittedFrame,
            deadlineFrame = deadlineFrame,
            backend = backend,
            targets = requests.mapIndexed { index, request ->
                Target(index, request.requestedFrame, request.region, request.semantic, reservation(request.region))
            },
        )
        schedules[id] = schedule
        reservedBytes = Math.addExact(reservedBytes, requestedBytes)
        return snapshot(schedule)
    }

    /** Called after the complete scene draw and before the window swap. */
    fun afterDraw(
        owner: Any,
        generation: Int,
        frame: Long,
        transferFactory: ScheduledCaptureTransferFactory,
        frameState: () -> ScheduledRenderFrameState,
    ) {
        val readbacks = synchronized(this) {
            abandonForeign(owner, generation)
            val work = mutableListOf<Pair<Schedule, Target>>()
            schedules.values.filter { it.owner === owner && it.generation == generation }.forEach { schedule ->
                expire(schedule, frame)
                schedule.targets.forEach { target ->
                    if (target.status == ScheduledCaptureStatus.COPY_PENDING && frame > requireNotNull(target.copiedFrame)) {
                        work += schedule to target
                    }
                }
            }
            work
        }
        readbacks.forEach { (schedule, target) -> readback(schedule, target, frame) }

        captureBoundary(owner, generation, frame, ScheduledCaptureSemantic.FRAMEBUFFER, transferFactory, frameState)
    }

    fun captureBoundary(
        owner: Any,
        generation: Int,
        frame: Long,
        semantic: ScheduledCaptureSemantic,
        transferFactory: ScheduledCaptureTransferFactory,
        frameState: () -> ScheduledRenderFrameState,
    ) {
        val copies = synchronized(this) {
            if (copyBudgetFrame != frame) {
                copyBudgetFrame = frame
                copiesThisFrame = 0
            }
            val availableCopies = (maxCopiesPerFrame - copiesThisFrame).coerceAtLeast(0)
            val work = mutableListOf<Pair<Schedule, Target>>()
            schedules.values.filter { it.owner === owner && it.generation == generation }.forEach { schedule ->
                expire(schedule, frame)
                schedule.targets.asSequence()
                    .filter { it.status == ScheduledCaptureStatus.SCHEDULED && it.semantic == semantic && it.requestedFrame <= frame }
                    .forEach { work += schedule to it }
            }
            work.sortedWith(compareBy({ it.second.requestedFrame }, { it.first.submittedFrame }, { it.second.index }))
                .take(availableCopies)
                .also { copiesThisFrame += it.size }
        }
        copies.forEach { (schedule, target) -> issueCopy(schedule, target, frame, transferFactory, frameState) }
    }

    @Synchronized
    fun hasActive(): Boolean = schedules.values.any { schedule ->
        schedule.targets.any { it.status !in FINAL }
    }

    @Synchronized
    fun hasDue(owner: Any, generation: Int, frame: Long, semantic: ScheduledCaptureSemantic): Boolean =
        schedules.values.any { schedule ->
            schedule.owner === owner && schedule.generation == generation &&
                schedule.targets.any { it.status == ScheduledCaptureStatus.SCHEDULED && it.semantic == semantic && it.requestedFrame <= frame }
        }

    @Synchronized
    fun collect(scheduleId: String, generation: Int, index: Int? = null): ScheduledCaptureCollection {
        val schedule = schedules[scheduleId] ?: throw NoSuchElementException("unknown capture schedule")
        require(schedule.generation == generation) { "capture schedule belongs to another generation" }
        if (index == null) return ScheduledCaptureCollection(snapshot(schedule), null)
        val target = schedule.targets.getOrNull(index) ?: throw NoSuchElementException("unknown capture target")
        val before = targetSnapshot(target)
        val bytes = target.png
        if (target.status == ScheduledCaptureStatus.READY && bytes != null) {
            target.png = null
            target.status = ScheduledCaptureStatus.COLLECTED
            release(target)
            return ScheduledCaptureCollection(snapshot(schedule), before, bytes, ScreenshotTaker.filename(requireNotNull(target.capturedAt)))
        }
        return ScheduledCaptureCollection(snapshot(schedule), before)
    }

    @Synchronized
    fun cancel(scheduleId: String, generation: Int): ScheduledCaptureSnapshot {
        val schedule = schedules[scheduleId] ?: throw NoSuchElementException("unknown capture schedule")
        require(schedule.generation == generation) { "capture schedule belongs to another generation" }
        cancel(schedule)
        return snapshot(schedule)
    }

    @Synchronized
    fun cancelOwner(owner: Any, generation: Int? = null) {
        schedules.values.filter { it.owner === owner && (generation == null || it.generation == generation) }.forEach(::cancel)
    }

    @Synchronized
    internal fun reservedBytes(): Long = reservedBytes

    private fun issueCopy(
        schedule: Schedule,
        target: Target,
        frame: Long,
        transferFactory: ScheduledCaptureTransferFactory,
        frameState: () -> ScheduledRenderFrameState,
    ) {
        try {
            val state = frameState().copy(sceneProbe = captureEvidence(schedule.owner, target.region, target.semantic))
            synchronized(this) {
                if (target.status != ScheduledCaptureStatus.SCHEDULED || frame > schedule.deadlineFrame) return
                target.copiedFrame = frame
                target.capturedAt = Instant.now()
                target.frameState = state
            }
            val copyStarted = System.nanoTime()
            val transfer = transferFactory.copy(target.region)
            val copyNanos = System.nanoTime() - copyStarted
            synchronized(this) {
                if (target.status != ScheduledCaptureStatus.SCHEDULED) {
                    transfer.close()
                    return
                }
                target.transfer = transfer
                target.copyNanos = copyNanos
                target.source = transfer.source
                target.pixelTransform = transfer.pixelTransform
                target.status = ScheduledCaptureStatus.COPY_PENDING
            }
            if (transfer.immediate) readback(schedule, target, frame)
        } catch (error: Throwable) {
            fail(target, error)
        }
    }

    private fun readback(schedule: Schedule, target: Target, frame: Long) {
        val transfer = synchronized(this) {
            if (target.status != ScheduledCaptureStatus.COPY_PENDING || frame > schedule.deadlineFrame) return
            requireNotNull(target.transfer)
        }
        try {
            val readbackStarted = System.nanoTime()
            val buffer = transfer.poll() ?: return
            val readbackNanos = System.nanoTime() - readbackStarted
            val depthMin = transfer.depthMin
            val depthMax = transfer.depthMax
            val depthNonFiniteCount = transfer.depthNonFiniteCount
            val depthSamples = transfer.depthSamples
            transfer.close()
            synchronized(this) {
                target.transfer = null
                target.readbackFrame = frame
                target.readbackNanos = readbackNanos
                target.depthMin = depthMin
                target.depthMax = depthMax
                target.depthNonFiniteCount = depthNonFiniteCount
                target.depthSamples = depthSamples
                target.status = ScheduledCaptureStatus.ENCODING
            }
            executor.execute { encode(schedule, target, buffer) }
        } catch (error: Throwable) {
            fail(target, error)
        }
    }

    private fun encode(schedule: Schedule, target: Target, buffer: TextureBuffer) {
        try {
            val encodingStarted = System.nanoTime()
            val bytes = encode(buffer)
            val encodingNanos = System.nanoTime() - encodingStarted
            require(bytes.size <= MAX_ATTACHMENT_BYTES) { "encoded capture exceeds the attachment limit" }
            synchronized(this) {
                if (target.status != ScheduledCaptureStatus.ENCODING) {
                    release(target)
                    return
                }
                target.png = bytes
                target.encodingNanos = encodingNanos
                target.status = ScheduledCaptureStatus.READY
            }
        } catch (error: Throwable) {
            fail(target, error)
        }
    }

    @Synchronized
    private fun fail(target: Target, error: Throwable) {
        if (target.status in FINAL) {
            release(target)
            return
        }
        runCatching { target.transfer?.close() }
        target.transfer = null
        target.failure = "${error::class.java.simpleName}: ${error.message}"
        target.status = ScheduledCaptureStatus.FAILED
        release(target)
    }

    private fun expire(schedule: Schedule, frame: Long) {
        if (frame <= schedule.deadlineFrame) return
        schedule.targets.filter { it.status !in FINAL }.forEach { target ->
            val encoding = target.status == ScheduledCaptureStatus.ENCODING
            runCatching { target.transfer?.close() }
            target.transfer = null
            target.png = null
            target.status = ScheduledCaptureStatus.DROPPED
            target.failure = "capture deadline exceeded"
            if (!encoding) release(target)
        }
    }

    private fun abandonForeign(owner: Any, generation: Int) {
        schedules.values.filter { it.owner !== owner || it.generation != generation }.forEach { schedule ->
            schedule.targets.filter { it.status !in FINAL }.forEach { target ->
                val encoding = target.status == ScheduledCaptureStatus.ENCODING
                runCatching { target.transfer?.close() }
                target.transfer = null
                target.png = null
                target.status = ScheduledCaptureStatus.CANCELLED
                target.failure = "render generation changed"
                if (!encoding) release(target)
            }
        }
    }

    private fun cancel(schedule: Schedule) {
        schedule.targets.filter { it.status !in FINAL }.forEach { target ->
            val encoding = target.status == ScheduledCaptureStatus.ENCODING
            runCatching { target.transfer?.close() }
            target.transfer = null
            target.png = null
            target.status = ScheduledCaptureStatus.CANCELLED
            if (!encoding) release(target)
        }
    }

    private fun release(target: Target) {
        if (target.released || target.status == ScheduledCaptureStatus.ENCODING) return
        if (target.png != null) return
        reservedBytes = Math.subtractExact(reservedBytes, target.reservedBytes)
        target.released = true
    }

    private fun pruneTerminalSchedules() {
        val iterator = schedules.iterator()
        while (iterator.hasNext() && schedules.size >= MAX_SCHEDULES) {
            val schedule = iterator.next().value
            if (schedule.targets.all { it.status in FINAL }) iterator.remove()
        }
    }

    private fun snapshot(schedule: Schedule) = ScheduledCaptureSnapshot(
        scheduleId = schedule.id,
        generation = schedule.generation,
        submittedFrame = schedule.submittedFrame,
        deadlineFrame = schedule.deadlineFrame,
        backend = schedule.backend,
        targets = schedule.targets.map(::targetSnapshot),
    )

    private fun targetSnapshot(target: Target) = ScheduledCaptureTargetSnapshot(
        index = target.index,
        requestedFrame = target.requestedFrame,
        copiedFrame = target.copiedFrame,
        readbackFrame = target.readbackFrame,
        copyNanos = target.copyNanos,
        readbackNanos = target.readbackNanos,
        encodingNanos = target.encodingNanos,
        status = target.status,
        late = target.copiedFrame?.let { it > target.requestedFrame } ?: false,
        ready = target.status == ScheduledCaptureStatus.READY,
        hasAttachment = target.status == ScheduledCaptureStatus.READY && target.png != null,
        region = target.region,
        semantic = target.semantic,
        source = target.source,
        pixelTransform = target.pixelTransform,
        depthMin = target.depthMin,
        depthMax = target.depthMax,
        depthNonFiniteCount = target.depthNonFiniteCount,
        depthSamples = target.depthSamples,
        capturedAt = target.capturedAt,
        frameState = target.frameState,
        failure = target.failure,
    )

    private fun reservation(region: ScheduledCaptureRegion): Long = Math.addExact(region.rawBytes, ENCODED_OVERHEAD_RESERVE)

    companion object {
        const val MAX_TARGETS_PER_SCHEDULE = 16
        const val MAX_SCHEDULES = 16
        const val MAX_TARGET_PIXELS = 4_194_304L
        const val MAX_SEMANTIC_DIMENSION = 256
        const val MAX_RESERVED_BYTES = 64L * 1024L * 1024L
        const val MAX_ATTACHMENT_BYTES = 16 * 1024 * 1024
        const val MAX_EXPIRE_AFTER_FRAMES = 3_600L
        const val MAX_TARGET_DELAY_FRAMES = 3_600L
        const val DEFAULT_EXPIRE_AFTER_FRAMES = 120L
        private const val MAX_COPIES_PER_FRAME = 4
        private const val ENCODED_OVERHEAD_RESERVE = 64L * 1024L
        private val FINAL = setOf(
            ScheduledCaptureStatus.COLLECTED,
            ScheduledCaptureStatus.DROPPED,
            ScheduledCaptureStatus.CANCELLED,
            ScheduledCaptureStatus.FAILED,
        )
    }
}
