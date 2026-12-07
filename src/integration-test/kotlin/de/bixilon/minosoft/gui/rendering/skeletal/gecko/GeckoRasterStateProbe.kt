/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.util.json.Jackson
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL13.*

/** Read-only state captured next to an isolated-quad draw. */
internal object GeckoRasterStateProbe {
    fun capture(): ObjectNode {
        val viewport = BufferUtils.createIntBuffer(4)
        glGetIntegerv(GL_VIEWPORT, viewport)
        return Jackson.MAPPER.createObjectNode().apply {
            put("subpixelBits", glGetInteger(GL_SUBPIXEL_BITS))
            put("sampleBuffers", glGetInteger(GL_SAMPLE_BUFFERS))
            put("samples", glGetInteger(GL_SAMPLES))
            put("multisample", glIsEnabled(GL_MULTISAMPLE))
            put("scissor", glIsEnabled(GL_SCISSOR_TEST))
            putArray("viewport").also { values -> for (i in 0..3) values.add(viewport[i]) }
        }
    }

    fun depth(x: Int, y: Int): Float {
        val value = BufferUtils.createFloatBuffer(1)
        glReadPixels(x, y, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, value)
        return value.get(0)
    }
}
