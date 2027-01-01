/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.system.opengl.buffer

import de.bixilon.minosoft.gui.rendering.RenderConstants
import de.bixilon.minosoft.gui.rendering.RenderingOptions
import de.bixilon.minosoft.gui.rendering.system.base.buffer.GpuBuffer
import de.bixilon.minosoft.gui.rendering.system.base.buffer.GpuBufferStates
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import de.bixilon.minosoft.gui.rendering.system.opengl.error.MemoryLeakException
import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceType
import org.lwjgl.opengl.GL15.*
import org.lwjgl.opengl.GL31.GL_COPY_READ_BUFFER

abstract class OpenGlGpuBuffer(
    protected var system: OpenGlRenderSystem,
) : GpuBuffer {
    private val creation: Exception? = if (RenderingOptions.debugGpuMemoryLeaks) Exception() else null
    final override var state: GpuBufferStates = GpuBufferStates.PREPARING
        private set

    protected var id: Int = -1
        private set

    protected abstract val glType: Int

    override fun init() {
        if (this.state != GpuBufferStates.PREPARING) throw IllegalStateException("Already initialized (buffer=$this, state=$state)")
        system.log { "Init gpu buffer $this" }
        id = gl { glGenBuffers() }
        system.resources.created(OpenGlResourceType.BUFFER, id)
        try {
            unsafeBind()
            initialUpload()
            unsafeUnbind()
            state = GpuBufferStates.INITIALIZED
        } catch (error: Throwable) {
            try {
                deleteBuffer()
            } catch (cleanup: Throwable) {
                error.addSuppressed(cleanup)
            }
            state = GpuBufferStates.UNLOADED
            throw error
        }
    }

    internal fun hasHandle(value: Int): Boolean = id >= 0 && id == value

    protected fun readWords(wordCount: Int, maxWords: Int): IntArray {
        require(maxWords in 1..4096) { "Buffer readback must be bounded to 4096 words" }
        check(state == GpuBufferStates.INITIALIZED)
        val words = IntArray(minOf(wordCount, maxWords))
        if (words.isEmpty()) return words
        // The copy target avoids changing a VAO's element-buffer attachment.
        val previous = system.boundBuffer.getOrDefault(GL_COPY_READ_BUFFER, 0)
        try {
            system.bindBuffer(GL_COPY_READ_BUFFER, id)
            gl { glGetBufferSubData(GL_COPY_READ_BUFFER, 0L, words) }
        } finally {
            system.bindBuffer(GL_COPY_READ_BUFFER, previous)
        }
        return words
    }

    protected abstract fun initialUpload()
    protected abstract fun unsafeDrop()

    protected fun unsafeBind() {
        if (system.boundBuffer[glType] == id) {
            return
        }
        system.bindBuffer(glType, id)
    }


    open fun bind() {
        assert(state == GpuBufferStates.INITIALIZED)
        unsafeBind()
    }

    protected fun unsafeUnbind() {
        if (RenderConstants.DIRTY_BUFFER_UNBIND) {
            // This is unclean, yes. But it is not required to do at all (we always bind another buffer), so this saves a ton of gl calls
            return
        }
        system.bindBuffer(glType, 0)
        system.boundBuffer -= glType
    }

    open fun unbind() {
        if (this.state != GpuBufferStates.INITIALIZED) throw IllegalStateException("Not uploaded (buffer=$this, state=$state)")
        unsafeUnbind()
    }

    override fun unload() {
        if (this.state != GpuBufferStates.INITIALIZED) throw IllegalStateException("Not uploaded (buffer=$this, state=$state)")
        deleteBuffer()
        state = GpuBufferStates.UNLOADED
    }

    private fun deleteBuffer() {
        if (id < 0) return
        gl { glDeleteBuffers(id) }
        system.resources.deleted(OpenGlResourceType.BUFFER, id)
        system.invalidateBuffer(id)
        id = -1
    }

    fun drop() {
        assert(state == GpuBufferStates.PREPARING)
        unsafeDrop()
        this.state = GpuBufferStates.UNLOADED
    }

    protected fun finalize() {
        if (state == GpuBufferStates.INITIALIZED && system.active) {
            MemoryLeakException("Buffer has not been unloaded!", cause = this.creation).printStackTrace()
        }
    }
}
