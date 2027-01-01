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

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.util.ScreenshotTaker
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture

/** Owns bounded screenshot readback, correlated metadata and the PNG attachment. */
internal object FramebufferCapture {
    fun register(registry: DebugOperationRegistry,
        onRender: ((RenderContext) -> DebugOperationResult) -> CompletableFuture<DebugOperationResult>): AutoCloseable =
        registry.register("client", "visual.capture") { _, body ->
            onRender { capture(it, body.path("includeScene").asBoolean(false), body.path("includeGuiGeometry").asBoolean(false)) }
        }

    fun capture(context: RenderContext, includeScene: Boolean = false, includeGuiGeometry: Boolean = false): DebugOperationResult {
        validate(context.window.size)
        val screenshot = context.screenshotTaker.capture()
        validate(screenshot.size)
        val bytes = ScreenshotTaker.encodePng(screenshot.buffer)
        val metadata = DebugJson.MAPPER.createObjectNode().apply {
            put("width", screenshot.size.x); put("height", screenshot.size.y)
            put("frame", screenshot.frame)
            put("capturedAt", screenshot.capturedAt.toString())
            put("sha256", MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
            put("suggestedFilename", screenshot.suggestedFilename)
            put("userScreenshotDirectory", context.screenshotTaker.userDirectory.toString())
            put("pixelFormat", "rgba8")
            put("origin", "top-left")
            set<JsonNode>("gui", GuiCapture.capture(context, includeGuiGeometry))
            set<ObjectNode>("camera", CameraCapture.capture(context))
            if (includeScene) set<ObjectNode>("scene", SceneReviewCapture.capture(context))
        }
        return DebugOperationResult.attachment(metadata, bytes, "image/png", screenshot.suggestedFilename)
    }

    fun validate(size: Vec2i) {
        if (size.x < 1 || size.y < 1 || size.x.toLong() * size.y > 16_777_216L) {
            throw DebugOperationException("limit_exceeded", "framebuffer dimensions are invalid or too large")
        }
    }

}
