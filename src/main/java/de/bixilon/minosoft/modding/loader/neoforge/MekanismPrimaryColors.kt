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

/** Original EnumColor marker order crosses a 16-column atlas row; alpha zero retains initial defaults. */
object MekanismPrimaryColors {
    val resource=ResourceLocation.of("mekanism:textures/colormap/primary.png")
    val defaults=java.util.List.copyOf(listOf(0x404040,0x366bd0,0x59c15f,0x00f3d0,0xc9071f,0xa460d9,0xffa160,0xcfcfcf,
        0x7a7a7a,0x559eff,0x75ff89,0x30fff9,0xff383c,0xd55ecb,0xffdd4f,0xffffff,0xa17649,0xffbcc4))
    fun load(assets: AssetsManager): List<Int> = try {
        val bytes=assets.getOrNull(resource)?.use {it.readNBytes(1048577)}
        if(bytes==null)defaults else {
            require(bytes.size<=1048576);val header=PNGDecoder(bytes.inputStream());require(header.width in 16..256 && header.height in 2..256)
            val image=bytes.inputStream().readTexture()
            java.util.List.copyOf(defaults.mapIndexed {index,fallback ->val pixel=image.getRGBA(index%16,index/16);if(pixel.alpha==0)fallback else pixel.rgb})
        }
    } catch(failure: Exception) {
        de.bixilon.minosoft.util.logging.Log.log(de.bixilon.minosoft.util.logging.LogMessageType.MOD_LOADING,de.bixilon.minosoft.util.logging.LogLevels.WARN) {"Cannot decode primary color palette; using initial defaults (${failure.javaClass.simpleName})."}
        defaults
    }
}
