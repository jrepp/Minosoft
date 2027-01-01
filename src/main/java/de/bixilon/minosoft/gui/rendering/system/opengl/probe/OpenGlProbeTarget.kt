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

import de.bixilon.minosoft.gui.rendering.system.opengl.resource.OpenGlResourceType
import org.lwjgl.opengl.GL33.*

/** Separate ray/raster targets grow within fixed limits and retain storage across mode switches. */
internal class OpenGlProbeTarget(private val resources: OpenGlProbeResources) {
    private val framebuffer = resources.name(OpenGlResourceType.FRAMEBUFFER, ::glGenFramebuffers)
    private val attachments = IntArray(4) { resources.name(OpenGlResourceType.TEXTURE, ::glGenTextures) }
    private var capacityWidth = 0
    private var capacityHeight = 0
    var allocations = 0L
        private set
    val storageBytes: Long get() = capacityWidth.toLong() * capacityHeight * 52L

    fun bind(width: Int, height: Int) {
        require(width in 1..256 && height in 1..256)
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer)
        if (width <= capacityWidth && height <= capacityHeight) return
        val nextWidth = maxOf(capacityWidth, capacity(width))
        val nextHeight = maxOf(capacityHeight, capacity(height))
        for (index in attachments.indices) {
            glBindTexture(GL_TEXTURE_2D, attachments[index])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
            val depth = index == 3
            glTexImage2D(GL_TEXTURE_2D, 0, if (depth) GL_DEPTH_COMPONENT32F else GL_RGBA32F,
                nextWidth, nextHeight, 0, if (depth) GL_DEPTH_COMPONENT else GL_RGBA, GL_FLOAT, 0L)
            glFramebufferTexture2D(GL_FRAMEBUFFER, if (depth) GL_DEPTH_ATTACHMENT else GL_COLOR_ATTACHMENT0 + index,
                GL_TEXTURE_2D, attachments[index], 0)
        }
        glDrawBuffers(intArrayOf(GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1, GL_COLOR_ATTACHMENT2))
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
        check(glGetError() == GL_NO_ERROR) { "Probe target allocation failed" }
        capacityWidth = nextWidth; capacityHeight = nextHeight
        allocations++
    }
    private fun capacity(required: Int): Int {
        var value = 1
        while (value < required) value *= 2
        return value
    }
}
