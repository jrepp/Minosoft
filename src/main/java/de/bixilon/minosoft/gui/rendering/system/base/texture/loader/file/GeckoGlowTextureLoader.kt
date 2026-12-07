/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file

import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.system.base.texture.loader.TextureLoader
import de.bixilon.minosoft.gui.rendering.system.base.texture.loader.TextureLoaderResult
import de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.FileTextureLoader.Companion.readImageProperties
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.readTexture

/** Loads one component of a GeckoLib glow-mask texture pair from the asset stack. */
class GeckoGlowTextureLoader(val base: ResourceLocation, val component: Component) : TextureLoader {
    enum class Component { BASE, GLOW }

    val mask = maskLocation(base)

    fun load(assets: AssetsManager): TextureLoaderResult {
        val baseImage = assets[base].readTexture()
        val maskImage = assets[mask].readTexture()
        val split = GeckoGlowMask.split(baseImage, maskImage)
        return TextureLoaderResult(if (component == Component.BASE) split.base else split.glow, assets.readImageProperties(base))
    }

    override fun load(context: RenderContext): TextureLoaderResult = load(context.session.assets)

    override fun toString() = "GeckoGlowTextureLoader($base, $component)"

    companion object {
        fun maskLocation(base: ResourceLocation): ResourceLocation {
            require(base.path.endsWith(".png")) { "Gecko glow base texture must be a PNG: $base" }
            return ResourceLocation(base.namespace, base.path.removeSuffix(".png") + "_glowmask.png")
        }
    }
}
