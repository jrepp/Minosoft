/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.system.opengl.probe

import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*

/** Raw diagnostic GL work restores real bindings so the host's state caches stay valid. */
internal class OpenGlProbeState : AutoCloseable {
    private val program = glGetInteger(GL_CURRENT_PROGRAM)
    private val vao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
    private val drawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)
    private val readFramebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING)
    private val viewport = BufferUtils.createIntBuffer(4).also { glGetIntegerv(GL_VIEWPORT, it) }
    private val active = glGetInteger(GL_ACTIVE_TEXTURE)
    private val textureBuffer = glGetInteger(GL_TEXTURE_BUFFER)
    private val packBuffer = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING)
    private val unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)
    private val packAlignment = glGetInteger(GL_PACK_ALIGNMENT)
    private val packRowLength = glGetInteger(GL_PACK_ROW_LENGTH)
    private val packSkipRows = glGetInteger(GL_PACK_SKIP_ROWS)
    private val packSkipPixels = glGetInteger(GL_PACK_SKIP_PIXELS)
    private val depthFunction = glGetInteger(GL_DEPTH_FUNC)
    private val depthMask = glGetBoolean(GL_DEPTH_WRITEMASK)
    private val depthRange = BufferUtils.createDoubleBuffer(2).also { glGetDoublev(GL_DEPTH_RANGE, it) }
    private val colorMask = BufferUtils.createByteBuffer(4).also { glGetBooleanv(GL_COLOR_WRITEMASK, it) }
    private val polygonMode = BufferUtils.createIntBuffer(2).also { glGetIntegerv(GL_POLYGON_MODE, it) }
    private val enables = intArrayOf(GL_DEPTH_TEST, GL_BLEND, GL_CULL_FACE, GL_SCISSOR_TEST,
        GL_STENCIL_TEST, GL_RASTERIZER_DISCARD, GL_FRAMEBUFFER_SRGB, GL_DITHER, GL_POLYGON_OFFSET_FILL,
        GL_DEPTH_CLAMP, GL_SAMPLE_COVERAGE, GL_SAMPLE_ALPHA_TO_COVERAGE, GL_SAMPLE_MASK, GL_MULTISAMPLE)
    private val enabled = enables.map { glIsEnabled(it) }
    private val textures = IntArray(3)
    private val texture2d = IntArray(3)
    init {
        for (unit in 0..2) {
            glActiveTexture(GL_TEXTURE0 + unit)
            textures[unit] = glGetInteger(GL_TEXTURE_BINDING_BUFFER)
            texture2d[unit] = glGetInteger(GL_TEXTURE_BINDING_2D)
        }
        glActiveTexture(active)
    }
    override fun close() {
        glUseProgram(program); glBindVertexArray(vao)
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFramebuffer)
        glBindFramebuffer(GL_READ_FRAMEBUFFER, readFramebuffer)
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
        glBindBuffer(GL_TEXTURE_BUFFER, textureBuffer)
        glBindBuffer(GL_PIXEL_PACK_BUFFER, packBuffer); glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer)
        glPixelStorei(GL_PACK_ALIGNMENT, packAlignment); glPixelStorei(GL_PACK_ROW_LENGTH, packRowLength)
        glPixelStorei(GL_PACK_SKIP_ROWS, packSkipRows); glPixelStorei(GL_PACK_SKIP_PIXELS, packSkipPixels)
        glDepthFunc(depthFunction); glDepthMask(depthMask); glDepthRange(depthRange[0], depthRange[1])
        glColorMask(colorMask[0].toInt() != 0, colorMask[1].toInt() != 0, colorMask[2].toInt() != 0, colorMask[3].toInt() != 0)
        glPolygonMode(GL_FRONT_AND_BACK, polygonMode[0])
        for (index in enables.indices) if (enabled[index]) glEnable(enables[index]) else glDisable(enables[index])
        for (unit in 0..2) {
            glActiveTexture(GL_TEXTURE0 + unit)
            glBindTexture(GL_TEXTURE_BUFFER, textures[unit]); glBindTexture(GL_TEXTURE_2D, texture2d[unit])
        }
        glActiveTexture(active)
    }
}
