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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import com.fasterxml.jackson.databind.node.ObjectNode
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** Maps a centered diagnostic crop into a larger framebuffer, without changing Z. */
internal data class GeckoViewportControl(val width: Int, val height: Int, val cropSize: Int = 256) {
    init {
        require(width in cropSize..4096 && height in cropSize..4096 && cropSize > 0)
        require((width - cropSize) % 2 == 0 && (height - cropSize) % 2 == 0)
    }
    val cropX get() = (width - cropSize) / 2
    val cropY get() = (height - cropSize) / 2

    fun remap(projection: MMat4f) {
        for (column in 0..3) {
            projection[0, column] *= cropSize.toFloat() / width
            projection[1, column] *= cropSize.toFloat() / height
        }
    }

    fun writeMetadata(target: ObjectNode) {
        val source = Path.of(requireNotNull(System.getProperty("gecko.repository"))).resolve("src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoViewportControl.kt")
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source)).joinToString("") { "%02x".format(it) }
        target.putObject("experimentalFullViewport").apply {
            put("width", width); put("height", height); put("cropSize", cropSize); put("sourceSha256", digest)
            put("scope", "Centered crop in full-size float-depth test framebuffer; not production parity")
        }
    }

    companion object {
        fun fromProperties(): GeckoViewportControl? {
            val width = System.getProperty("gecko.experimentalViewportWidth")
            val height = System.getProperty("gecko.experimentalViewportHeight")
            require((width == null) == (height == null)) { "Both experimental viewport dimensions are required" }
            return width?.let { GeckoViewportControl(it.toInt(), requireNotNull(height).toInt()) }
        }
    }
}
