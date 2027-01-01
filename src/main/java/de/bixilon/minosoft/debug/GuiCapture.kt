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
package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.node.ArrayNode
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.gui.GUIMeshElement
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates

/** Bounded retained GUI mesh state sampled alongside a framebuffer, on the render thread. */
internal object GuiCapture {
    fun capture(context: RenderContext, includeGeometry: Boolean = false): ArrayNode = DebugJson.MAPPER.createArrayNode().apply {
        for (entry in context.renderer[GUIRenderer]?.gui?.elementOrder.orEmpty().take(16)) {
            if (entry !is GUIMeshElement<*>) continue
            addObject().apply {
                put("element", entry.element.javaClass.simpleName)
                put("state", entry.state.name)
                put("meshState", entry.mesh?.state?.name)
                put("vertices", entry.mesh?.buffer?.vertices ?: 0)
                put("cacheRevision", entry.element.cache.revision)
                put("cacheUpToDate", entry.element.cacheUpToDate)
                put("cacheEnabled", entry.element.cacheEnabled)
                if (includeGeometry) {
                    entry.mesh?.takeIf { it.state == MeshStates.LOADED }?.buffer?.hasExpectedDrawBindings()?.let {
                        put("expectedDrawBindings", it)
                    }
                    val cpu = entry.element.cache.data
                    put("cacheWords", cpu.size)
                    putArray("packedQuads").apply {
                        for (q in 0 until minOf(cpu.size / 24, 256)) {
                            val at = q * 24
                            addArray().apply {
                                for (word in intArrayOf(0, 1, 12, 13, 4, 5)) add(cpu[at + word].toRawBits())
                            }
                        }
                    }
                    entry.mesh?.takeIf { it.state == MeshStates.LOADED }?.buffer?.readBackIndices(4096)?.let { indices ->
                        putArray("indices").apply { for (index in indices) add(index) }
                    }
                    val gpu = entry.mesh?.takeIf { it.state == MeshStates.LOADED }?.buffer?.readBackWords(4096)
                    if (gpu != null) {
                        put("readBackWords", gpu.size)
                        val compared = minOf(cpu.size, gpu.size)
                        put("comparedWords", compared)
                        var mismatches = 0
                        val examples = putArray("mismatches")
                        for (i in 0 until compared) {
                            val expected = cpu[i].toRawBits()
                            if (expected == gpu[i]) continue
                            mismatches++
                            if (examples.size() < 16) examples.addObject().apply {
                                put("word", i); put("cpu", expected); put("gpu", gpu[i])
                            }
                        }
                        put("mismatchCount", mismatches)
                    }
                }
            }
        }
    }
}
