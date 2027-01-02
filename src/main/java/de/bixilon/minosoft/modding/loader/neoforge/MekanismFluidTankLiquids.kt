/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.gui.rendering.models.item.ItemCuboidLayer
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture

/** Pinned ChemicalConstants/FluidDeferredRegister/NeoForge vanilla item-fluid materials. */
object MekanismFluidTankLiquids {
    data class Material(val texture: String, val tint: Int)
    val materials: Map<String, Material> = java.util.Map.copyOf(buildMap {
        val chemicalColors = mapOf("hydrogen" to 0xffffff, "oxygen" to 0x6ce2ff, "chlorine" to 0xcfe800,
            "sulfur_dioxide" to 0xa99d90, "sulfur_trioxide" to 0xce6c6c, "sulfuric_acid" to 0x82802b,
            "hydrogen_chloride" to 0xa8f1e9, "ethene" to 0xeaccf9, "sodium" to 0xe9fef4,
            "superheated_sodium" to 0xd19469, "lithium" to 0xeba400, "hydrofluoric_acid" to 0xc6c7bd,
            "uranium_oxide" to 0xe1f573, "uranium_hexafluoride" to 0x809960,
            "brine" to 0xfeef9c, "nutritional_paste" to 0xeb6ca3)
        chemicalColors.forEach { (name, tint) -> put("mekanism:$name", Material("mekanism:liquid/liquid", tint)) }
        put("mekanism:heavy_water", Material("minecraft:block/water_still", 0x0d1455))
        put("minecraft:water", Material("minecraft:block/water_still", 0x3f76e4))
        put("minecraft:lava", Material("minecraft:block/lava_still", 0xffffff))
    })

    fun prepare(textures: TextureManager, capacity: () -> Int?): (ItemStack) -> ItemCuboidLayer? {
        for (path in listOf("pigment/base", "slurry/dirty", "slurry/clean", "infuse_type/base", "liquid/steam")) {
            textures.static.create(ResourceLocation("mekanism", path).texture())
        }
        val loaded: Map<String, Pair<Texture, Int>> = materials.mapValues { (_, material) ->
            textures.static.create(ResourceLocation.of(material.texture).texture()) to material.tint
        }
        return { stack ->
            // The packet decoder bounds NBT. Invalid/unsupported render attachments
            // retain the explicitly partial shell rather than breaking every draw.
            val contents = try { MekanismFluidTankContents.read(Mekanism21.itemData(stack)) } catch (_: IllegalArgumentException) { null }
            contents?.let { filled ->
                val split = filled.fluid.split(':', limit = 2)
                val id = "${split[0]}:${split[1].removePrefix("flowing_")}"
                loaded[id]?.let { (texture, color) ->
                    capacity()?.let { current ->
                        ItemCuboidLayer(Vec3f(0.135f, 0.12375f, 0.135f), Vec3f(0.865f, filled.top(current), 0.865f), texture, RGBColor(color))
                    }
                }
            }
        }
    }
}
