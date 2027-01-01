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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGB8Buffer
import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceType
import org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT
import org.lwjgl.opengl.GL11.GL_RGB
import org.lwjgl.opengl.GL11.GL_RGBA
import org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT
import org.lwjgl.opengl.GL11.GL_FLOAT
import org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL11.glPixelStorei
import org.lwjgl.opengl.GL11.glReadPixels
import org.lwjgl.opengl.GL15.GL_STREAM_READ
import org.lwjgl.opengl.GL15.glBufferData
import org.lwjgl.opengl.GL15.glDeleteBuffers
import org.lwjgl.opengl.GL15.glGenBuffers
import org.lwjgl.opengl.GL15.glUnmapBuffer
import org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER
import org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING
import org.lwjgl.opengl.GL30.GL_MAP_READ_BIT
import org.lwjgl.opengl.GL30.glMapBufferRange
import org.lwjgl.opengl.GL32.GL_ALREADY_SIGNALED
import org.lwjgl.opengl.GL32.GL_CONDITION_SATISFIED
import org.lwjgl.opengl.GL32.GL_SYNC_GPU_COMMANDS_COMPLETE
import org.lwjgl.opengl.GL32.GL_WAIT_FAILED
import org.lwjgl.opengl.GL32.glClientWaitSync
import org.lwjgl.opengl.GL32.glDeleteSync
import org.lwjgl.opengl.GL32.glFenceSync
import org.lwjgl.opengl.GL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

internal enum class ScheduledCaptureReadFormat(
    val glFormat: Int,
    val glType: Int,
    val bytesPerPixel: Int,
    val transform: String,
) {
    RGB8(GL_RGB, GL_UNSIGNED_BYTE, 3, "rgb8"),
    RGBA8(GL_RGBA, GL_UNSIGNED_BYTE, 4, "rgba8"),
    DEPTH_FLOAT(GL_DEPTH_COMPONENT, GL_FLOAT, 4, "depth_float_to_grayscale8"),
}

/** Issues a framebuffer-to-PBO copy now and maps it only after its fence signals. */
internal object OpenGlScheduledScreenshot {
    fun copy(
        system: OpenGlRenderSystem,
        framebufferHeight: Int,
        region: ScheduledCaptureRegion,
        format: ScheduledCaptureReadFormat = ScheduledCaptureReadFormat.RGB8,
        source: String = "default_framebuffer",
    ): ScheduledCaptureTransfer {
        val byteCount = Math.multiplyExact(Math.toIntExact(region.pixels), format.bytesPerPixel)
        val capabilities = GL.getCapabilities()
        if (!capabilities.OpenGL21 || !capabilities.OpenGL32) {
            val previousAlignment = gl { glGetInteger(GL_PACK_ALIGNMENT) }
            val bytes = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
            try {
                gl { glPixelStorei(GL_PACK_ALIGNMENT, 1) }
                gl {
                    glReadPixels(
                        region.x,
                        framebufferHeight - region.y - region.height,
                        region.width,
                        region.height,
                        format.glFormat,
                        format.glType,
                        bytes,
                    )
                }
            } finally {
                gl { glPixelStorei(GL_PACK_ALIGNMENT, previousAlignment) }
            }
            val result = textureBuffer(Vec2i(region.width, region.height), ByteArray(byteCount).also { bytes.clear().get(it) }, format)
            val sourceName = source
            return object : ScheduledCaptureTransfer {
                override val immediate = true
                override val source = sourceName
                override val pixelTransform = format.transform
                override val depthMin = result.depthMin
                override val depthMax = result.depthMax
                override val depthNonFiniteCount = result.depthNonFiniteCount
                override val depthSamples = result.depthSamples
                private var available: TextureBuffer? = result.buffer
                override fun poll(): TextureBuffer? = available.also { available = null }
                override fun close() { available = null }
            }
        }
        val previousBuffer = gl { glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING) }
        val previousAlignment = gl { glGetInteger(GL_PACK_ALIGNMENT) }
        val buffer = gl { glGenBuffers() }
        system.resources.created(OpenGlResourceType.BUFFER, buffer)
        var fence = 0L
        try {
            system.bindBuffer(GL_PIXEL_PACK_BUFFER, buffer)
            gl { glBufferData(GL_PIXEL_PACK_BUFFER, byteCount.toLong(), GL_STREAM_READ) }
            gl { glPixelStorei(GL_PACK_ALIGNMENT, 1) }
            gl {
                glReadPixels(
                    region.x,
                    framebufferHeight - region.y - region.height,
                    region.width,
                    region.height,
                    format.glFormat,
                    format.glType,
                    0L,
                )
            }
            fence = gl { glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0) }
            check(fence != 0L) { "OpenGL did not create a scheduled-capture fence" }
            return Transfer(system, buffer, fence, Vec2i(region.width, region.height), byteCount, format, source)
        } catch (error: Throwable) {
            if (fence != 0L) runCatching { gl { glDeleteSync(fence) } }.onFailure(error::addSuppressed)
            runCatching { deleteBuffer(system, buffer) }.onFailure(error::addSuppressed)
            throw error
        } finally {
            gl { glPixelStorei(GL_PACK_ALIGNMENT, previousAlignment) }
            system.bindBuffer(GL_PIXEL_PACK_BUFFER, previousBuffer)
        }
    }

    private class Transfer(
        private val system: OpenGlRenderSystem,
        private var buffer: Int,
        private var fence: Long,
        private val size: Vec2i,
        private val byteCount: Int,
        private val format: ScheduledCaptureReadFormat,
        override val source: String,
    ) : ScheduledCaptureTransfer {
        override val pixelTransform: String get() = format.transform
        override var depthMin: Float? = null
            private set
        override var depthMax: Float? = null
            private set
        override var depthNonFiniteCount: Int = 0
            private set
        override var depthSamples: List<ScheduledDepthSample> = emptyList()
            private set
        override fun poll(): TextureBuffer? {
            check(buffer != 0 && fence != 0L) { "scheduled capture transfer is closed" }
            return when (gl { glClientWaitSync(fence, 0, 0L) }) {
                GL_ALREADY_SIGNALED, GL_CONDITION_SATISFIED -> readback()
                GL_WAIT_FAILED -> error("scheduled capture fence wait failed")
                else -> null
            }
        }

        private fun readback(): TextureBuffer {
            val previousBuffer = gl { glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING) }
            system.bindBuffer(GL_PIXEL_PACK_BUFFER, buffer)
            try {
                val mapped = gl {
                    glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0L, byteCount.toLong(), GL_MAP_READ_BIT)
                } ?: error("scheduled capture PBO could not be mapped")
                val bytes = ByteArray(byteCount)
                try {
                    mapped.get(bytes)
                } finally {
                    check(gl { glUnmapBuffer(GL_PIXEL_PACK_BUFFER) }) { "scheduled capture PBO became invalid while mapped" }
                }
                val converted = textureBuffer(size, bytes, format)
                depthMin = converted.depthMin
                depthMax = converted.depthMax
                depthNonFiniteCount = converted.depthNonFiniteCount
                depthSamples = converted.depthSamples
                return converted.buffer
            } finally {
                system.bindBuffer(GL_PIXEL_PACK_BUFFER, previousBuffer)
            }
        }

        override fun close() {
            var failure: Throwable? = null
            val ownedFence = fence
            fence = 0L
            if (ownedFence != 0L) {
                runCatching { gl { glDeleteSync(ownedFence) } }.onFailure { failure = it }
            }
            val ownedBuffer = buffer
            buffer = 0
            if (ownedBuffer != 0) {
                runCatching { deleteBuffer(system, ownedBuffer) }.onFailure { cleanup ->
                    failure?.addSuppressed(cleanup) ?: run { failure = cleanup }
                }
            }
            failure?.let { throw it }
        }
    }

    private fun deleteBuffer(system: OpenGlRenderSystem, buffer: Int) {
        system.invalidateBuffer(buffer)
        gl { glDeleteBuffers(buffer) }
        system.resources.deleted(OpenGlResourceType.BUFFER, buffer)
    }

    private data class Converted(
        val buffer: TextureBuffer,
        val depthMin: Float? = null,
        val depthMax: Float? = null,
        val depthNonFiniteCount: Int = 0,
        val depthSamples: List<ScheduledDepthSample> = emptyList(),
    )

    private fun textureBuffer(size: Vec2i, bytes: ByteArray, format: ScheduledCaptureReadFormat): Converted = when (format) {
        ScheduledCaptureReadFormat.RGB8 -> Converted(RGB8Buffer(size, bytes))
        ScheduledCaptureReadFormat.RGBA8 -> Converted(RGBA8Buffer(size, bytes))
        ScheduledCaptureReadFormat.DEPTH_FLOAT -> {
            val floats = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).asFloatBuffer()
            val grayscale = ByteArray(size.x * size.y * 3)
            var minimum = Float.POSITIVE_INFINITY
            var maximum = Float.NEGATIVE_INFINITY
            var nonFinite = 0
            val samples = ArrayList<ScheduledDepthSample>(minOf(MAX_DEPTH_SAMPLES, floats.remaining()))
            val sampleIndices = de.bixilon.minosoft.gui.rendering.probe.ProbeDepthSampling.indices(size.x, size.y)
            var nextSample = 0
            for (index in 0 until floats.remaining()) {
                val depth = floats[index]
                if (depth.isFinite()) {
                    minimum = minOf(minimum, depth)
                    maximum = maxOf(maximum, depth)
                } else {
                    nonFinite++
                }
                if (nextSample < sampleIndices.size && index == sampleIndices[nextSample]) {
                    nextSample++
                    samples += ScheduledDepthSample(index % size.x, size.y - 1 - index / size.x, depth)
                }
                val value = if (depth.isFinite()) {
                    (depth.coerceIn(0.0f, 1.0f) * 255.0f).roundToInt().toByte()
                } else {
                    0.toByte()
                }
                grayscale[index * 3] = value
                grayscale[index * 3 + 1] = value
                grayscale[index * 3 + 2] = value
            }
            Converted(
                RGB8Buffer(size, grayscale),
                minimum.takeIf { it.isFinite() },
                maximum.takeIf { it.isFinite() },
                nonFinite,
                samples,
            )
        }
    }

    private const val MAX_DEPTH_SAMPLES = 64
}
