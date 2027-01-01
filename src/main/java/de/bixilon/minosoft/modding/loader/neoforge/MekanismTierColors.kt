/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.readTexture
import de.matthiasmann.twl.utils.PNGDecoder

/** Pinned BaseTier marker order and initial-load fallback; only RGB crosses into native materials. */
object MekanismTierColors {
    val resource = ResourceLocation.of("mekanism:textures/colormap/tiers.png")
    val defaults: Map<String, Int> = java.util.Collections.unmodifiableMap(linkedMapOf(
        "basic" to 0x5fffb8, "advanced" to 0xff806a, "elite" to 0x4bf8ff,
        "ultimate" to 0xf787ff, "creative" to 0x585858))

    /** Called during model/renderer preparation, never by a per-frame material sampler. */
    fun load(assets: AssetsManager): Map<String, Int> {
        return try {
            val stream = assets.getOrNull(resource) ?: return defaults
            val encoded = stream.use { it.readNBytes(MAX_BYTES + 1) }
            require(encoded.size <= MAX_BYTES) { "Tier palette exceeds its encoded budget." }
            val header = PNGDecoder(encoded.inputStream())
            require(header.width in defaults.size..256 && header.height in 1..256) { "Invalid tier palette dimensions." }
            val pixels = encoded.inputStream().readTexture()
            val colors = defaults.entries.mapIndexed { index, entry ->
                val pixel = pixels.getRGBA(index, 0)
                entry.key to if (pixel.alpha == 0) entry.value else pixel.rgb
            }.toMap()
            java.util.Collections.unmodifiableMap(colors)
        } catch (failure: Exception) {
            de.bixilon.minosoft.util.logging.Log.log(de.bixilon.minosoft.util.logging.LogMessageType.MOD_LOADING, de.bixilon.minosoft.util.logging.LogLevels.WARN) {
                "Cannot decode tier palette $resource; using initial tier defaults (${failure.javaClass.simpleName})."
            }
            // Original initial loading retains BaseTier defaults for absent/broken atlases.
            defaults
        }
    }
    private const val MAX_BYTES = 1024 * 1024
}
