/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.minosoft.assets.util.AssetsOptions
import de.bixilon.minosoft.data.text.BaseComponent
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.data.text.events.click.ClickCallbackClickEvent
import de.bixilon.minosoft.data.text.events.click.OpenFileClickEvent
import de.bixilon.minosoft.data.text.events.hover.TextHoverEvent
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu.confirmation.DeleteScreenshotDialog
import de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil
import de.bixilon.minosoft.terminal.RunConfiguration
import java.io.File
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.imageio.ImageIO
import org.lwjgl.opengl.GL


data class CapturedScreenshot(
    val buffer: TextureBuffer,
    val size: Vec2i,
    val frame: Long,
    val capturedAt: Instant,
    val suggestedFilename: String,
)

class ScreenshotTaker(
    private val context: RenderContext,
) {
    val userDirectory: Path
        get() = standardDirectory(RunConfiguration.home)

    private fun createMessage(file: File): ChatComponent {
        var deleted = false

        val component = BaseComponent()
        component += "§aScreenshot saved: "
        component += TextComponent(file.name).apply {
            color = ChatColors.WHITE
            underline()
            clickEvent = OpenFileClickEvent(file)
            hoverEvent = TextHoverEvent("Click to open")
        }
        component += " "
        component += TextComponent("[DELETE]").apply {
            color = ChatColors.RED
            bold()
            clickEvent = ClickCallbackClickEvent {
                if (deleted || !file.exists()) {
                    return@ClickCallbackClickEvent
                }
                DeleteScreenshotDialog(context.renderer[GUIRenderer] ?: return@ClickCallbackClickEvent, file) {
                    deleted = true
                    hoverEvent = TextHoverEvent("§cAlready deleted!")
                    clickEvent = null
                    component.strikethrough() // ToDo: TextComponents are non mutable when passed to the renderer
                }.show()
            }
            hoverEvent = TextHoverEvent("Click to delete screenshot")
        }

        return component
    }

    private fun store(buffer: TextureBuffer, base: Path, time: Instant) {
        try {
            val file = destinationFile(base, time)
            TextureUtil.dump(file, buffer, false, true)

            val message = createMessage(file)
            context.session.util.sendInternal(message)
        } catch (exception: Exception) {
            exception.fail()
        }
    }

    fun capture(time: Instant = Instant.now()): CapturedScreenshot {
        val size = context.window.size
        val buffer = context.system.readPixels(Vec2i.EMPTY, size)
        return CapturedScreenshot(
            buffer = buffer,
            size = size,
            frame = context.frameNumber,
            capturedAt = time,
            suggestedFilename = filename(time),
        )
    }

    internal val scheduledCaptureBackend: String
        get() = if (supportsPboCapture()) "pbo_fence" else "synchronous_fallback"

    internal fun beginScheduledCapture(region: ScheduledCaptureRegion): ScheduledCaptureTransfer {
        val size = context.window.size
        region.validate(size.x, size.y)
        val system = context.system
        if (system is OpenGlRenderSystem && supportsPboCapture()) {
            return OpenGlScheduledScreenshot.copy(system, size.y, region)
        }
        val buffer = system.readPixels(
            Vec2i(region.x, size.y - region.y - region.height),
            Vec2i(region.width, region.height),
        )
        return object : ScheduledCaptureTransfer {
            override val immediate: Boolean = true
            private var available: TextureBuffer? = buffer

            override fun poll(): TextureBuffer? = available.also { available = null }
            override fun close() { available = null }
        }
    }

    private fun supportsPboCapture(): Boolean {
        if (context.system !is OpenGlRenderSystem) return false
        val capabilities = runCatching { GL.getCapabilities() }.getOrNull() ?: return false
        return capabilities.OpenGL21 && capabilities.OpenGL32
    }

    fun takeScreenshot() {
        try {
            val screenshot = capture()
            val path = userDirectory
            DefaultIOPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.HIGHER) {
                store(screenshot.buffer, path, screenshot.capturedAt)
            }
        } catch (exception: Exception) {
            exception.fail()
        }
    }

    private fun Throwable?.fail() {
        this?.printStackTrace()
        context.session.util.sendInternal("§cFailed to make a screenshot: ${this?.message}")
    }

    companion object {
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter
            .ofPattern("yyyy-MM-dd_HH.mm.ss")
            .withZone(ZoneId.systemDefault())

        internal fun standardDirectory(home: Path): Path = home / "screenshots"

        internal fun filename(time: Instant): String = "${DATE_FORMATTER.format(time)}.png"

        internal fun encodePng(buffer: TextureBuffer): ByteArray {
            val image = BufferedImage(buffer.size.x, buffer.size.y, BufferedImage.TYPE_INT_ARGB)
            for (x in 0 until buffer.size.x) for (y in 0 until buffer.size.y) {
                image.setRGB(x, buffer.size.y - 1 - y, buffer.getRGBA(x, y).argb)
            }
            return ByteArrayOutputStream().use { output ->
                check(ImageIO.write(image, "png", output)) { "PNG encoder is unavailable" }
                output.toByteArray()
            }
        }

        internal fun destinationFile(base: Path, time: Instant): File {
            val timestamp = DATE_FORMATTER.format(time)
            var filename = "$timestamp.png"
            var index = 1

            while ((base / filename).toFile().exists()) {
                filename = "${timestamp}_${index++}.png"
                if (index > AssetsOptions.MAX_FILE_CHECKING) {
                    throw IllegalStateException("There are already > ${AssetsOptions.MAX_FILE_CHECKING} screenshots with this date! Please try again later!")
                }
            }
            return (base / filename).toFile()
        }
    }
}
