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

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.gui.rendering.RenderContext

/** Camera state sampled on the render thread during final-framebuffer capture. */
internal object CameraCapture {
    fun capture(context: RenderContext): ObjectNode {
        val eye = context.camera.view.view.eyePosition
        val matrix = context.camera.matrix.projectionMatrix
        val fog = context.camera.fog.state
        return DebugJson.MAPPER.createObjectNode().apply {
            put("sampleFrame", context.frameNumber)
            putObject("eye").apply {
                put("x", eye.x); put("y", eye.y); put("z", eye.z)
            }
            putArray("projectionRowMajor").also { projection ->
                for (row in 0..3) for (column in 0..3) projection.add(matrix[row, column])
            }
            put("width", context.window.size.x)
            put("height", context.window.size.y)
            putObject("environment").apply {
                put("sampleFrame", context.frameNumber)
                put("timeOfDay", context.session.world.presentationTime.time)
                put("rain", context.session.world.presentationWeather.rain)
                put("thunder", context.session.world.presentationWeather.thunder)
            }
            putObject("biome").apply {
                put("sampleFrame", context.frameNumber)
                val biome = context.session.camera.entity.physics.positionInfo.biome
                put("identifier", biome?.identifier?.toString())
                biome?.fogColor?.let { put("fogRgb", it.rgb) } ?: putNull("fogRgb")
                biome?.skyColor?.let { put("skyRgb", it.rgb) } ?: putNull("skyRgb")
                put("scope", "camera entity physics position; not the blended eye-position sample")
            }
            putObject("fog").apply {
                put("sampleFrame", context.frameNumber)
                put("enabled", fog.enabled)
                put("shape", fog.shape.shaderId)
                put("start", fog.start)
                put("end", fog.end)
                fog.color?.let { color ->
                    putArray("colorRgba").add(color.red).add(color.green).add(color.blue).add(color.alpha)
                } ?: putNull("colorRgba")
            }
        }
    }
}
