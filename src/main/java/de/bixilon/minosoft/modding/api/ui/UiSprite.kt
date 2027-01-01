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

package de.bixilon.minosoft.modding.api.ui

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import java.util.concurrent.atomic.AtomicBoolean

/** A part of an image, in pixels of an image that is [imageWidth] to [imageHeight]. */
data class UiSprite(
    val image: ResourceLocation,
    val u: Float,
    val v: Float,
    val width: Float,
    val height: Float,
    val imageWidth: Float = 256.0f,
    val imageHeight: Float = 256.0f,
) {
    init {
        require(imageWidth > 0.0f && imageHeight > 0.0f) { "An image needs a size." }
        require(u >= 0.0f && v >= 0.0f && width > 0.0f && height > 0.0f && u + width <= imageWidth && v + height <= imageHeight) { "A sprite must be inside of its image." }
    }

    fun part(x: Float, y: Float, width: Float, height: Float) = copy(u = u + x, v = v + y, width = width, height = height)
}

/**
 * The images mods draw with. The graphics card gets all images at once when the window opens, so they have to be
 * registered before. A resource pack can replace them like any other.
 */
object UiImages {
    private val images = linkedMapOf<ResourceLocation, Int>()

    fun register(image: ResourceLocation): AutoCloseable {
        synchronized(images) { images.merge(image, 1, Int::plus) }
        val open = AtomicBoolean(true)
        return AutoCloseable {
            if (open.getAndSet(false)) synchronized(images) { images.computeIfPresent(image) { _, uses -> (uses - 1).takeIf { it > 0 } } }
        }
    }

    fun registered(): Set<ResourceLocation> = synchronized(images) { images.keys.toSet() }

    fun load(context: RenderContext) {
        for (image in registered()) context.textures.static.create(image, mipmaps = false)
    }
}
