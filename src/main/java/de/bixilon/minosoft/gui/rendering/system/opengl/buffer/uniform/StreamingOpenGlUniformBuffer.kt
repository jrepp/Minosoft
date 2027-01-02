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

package de.bixilon.minosoft.gui.rendering.system.opengl.buffer.uniform

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL15.GL_STREAM_DRAW
import org.lwjgl.opengl.GL15.glBufferData
import org.lwjgl.opengl.GL15.glUnmapBuffer
import org.lwjgl.opengl.GL30.GL_MAP_INVALIDATE_RANGE_BIT
import org.lwjgl.opengl.GL30.GL_MAP_UNSYNCHRONIZED_BIT
import org.lwjgl.opengl.GL30.GL_MAP_WRITE_BIT
import org.lwjgl.opengl.GL30C.nglMapBufferRange
import org.lwjgl.opengl.GL31.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT
import org.lwjgl.system.MemoryUtil
import org.lwjgl.system.MemoryUtil.memFree
import java.nio.FloatBuffer

/**
 * A uniform buffer that is uploaded many times per frame, once per draw.
 * Writing to the same memory again makes the driver wait for (or copy) what previous draws still use,
 * so every upload goes to the next free part of a bigger buffer.
 */
class StreamingOpenGlUniformBuffer(
    system: OpenGlRenderSystem,
    bindingIndex: Int,
    override var data: FloatBuffer,
) : OpenGlUniformBuffer(system, bindingIndex), FloatUniformBuffer {
    override val size get() = FloatOpenGlUniformBuffer.bindingSizeBytes(data.limit())
    private lateinit var ring: UniformBufferRing

    override fun initialUpload() {
        ring = UniformBufferRing(maxOf(CAPACITY, size), size, gl { glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT) })
        allocate()
        data.position(0)
        write(0, size)
    }

    private fun allocate() = gl { glBufferData(glType, ring.capacity.toLong(), GL_STREAM_DRAW) }

    private fun write(offset: Int, bytes: Int) {
        system.work.uniformBufferUpload(bytes.toLong())
        // nobody uses this part, so there is nothing to wait for. glBufferSubData would do so anyway (at least on macOS)
        val target = gl { nglMapBufferRange(glType, offset.toLong(), bytes.toLong(), GL_MAP_WRITE_BIT or GL_MAP_UNSYNCHRONIZED_BIT or GL_MAP_INVALIDATE_RANGE_BIT) }
        check(target != MemoryUtil.NULL) { "Can not map uniform buffer!" }
        MemoryUtil.memCopy(MemoryUtil.memAddress(data, 0), target, bytes.toLong())
        gl { glUnmapBuffer(glType) }
    }

    override fun upload() = upload(0, data.limit() - 1)

    /** Everything after [end] is undefined afterwards, everything before [start] is uploaded too. */
    override fun upload(start: Int, end: Int) {
        check(initialSize == size) { "Can not change buffer size!" }
        FloatOpenGlUniformBuffer.uploadByteCount(start, end, data.limit())
        val bytes = FloatOpenGlUniformBuffer.bindingSizeBytes(end + 1)
        bind()
        if (ring.next(bytes)) allocate() // previous draws keep the old memory
        write(ring.offset, bytes)
        bindIndexed()
    }

    override fun bindIndexed() = system.bindBufferRange(glType, bindingIndex, id, ring.offset.toLong(), size.toLong())

    override fun unsafeDrop() {
        if (data.isDirect) memFree(data)
        this::data.forceSet(null)
    }

    private companion object {
        const val CAPACITY = 1 shl 20
    }
}
