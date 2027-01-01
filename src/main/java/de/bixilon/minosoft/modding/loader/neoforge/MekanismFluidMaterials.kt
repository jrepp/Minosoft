/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.text.formatting.color.RGBAColor

/** Exact ChemicalConstants/FluidDeferredRegister/GeneratorsFluids appearance for the pinned liquid registrations. */
object MekanismFluidMaterials {
    val all: Map<String,NeoForgeFluidContainerModels.Fluid> = java.util.Collections.unmodifiableMap(buildMap {
        fun fluid(texture: String,color: Int,light: Int=0)=NeoForgeFluidContainerModels.Fluid(texture,
            RGBAColor(color shr 16 and 255,color shr 8 and 255,color and 255,255),light)
        for((id,material) in MekanismFluidTankLiquids.materials) if(id.startsWith("mekanism:")) put(id,fluid(material.texture,material.tint))
        put("mekanism:steam",fluid("mekanism:liquid/steam",0xffffff))
        put("mekanismgenerators:deuterium",fluid("mekanism:liquid/liquid",0xff3232))
        put("mekanismgenerators:fusion_fuel",fluid("mekanism:liquid/liquid",0x7e007d))
        put("mekanismgenerators:tritium",fluid("mekanism:liquid/liquid",0x64ff70))
        put("mekanismgenerators:bioethanol",fluid("mekanism:liquid/liquid",0xceeb3d,15))
    })
}
