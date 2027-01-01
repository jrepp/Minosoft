/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.text.formatting.color.RGBAColor

/** Pinned IEFluids constructors: authored still textures, default opaque white tint and no emission. */
object ImmersiveEngineeringFluidMaterials {
    val all: Map<String, NeoForgeFluidContainerModels.Fluid> = java.util.Collections.unmodifiableMap(
        mapOf("creosote" to "creosote", "plantoil" to "plantoil", "ethanol" to "ethanol", "biodiesel" to "biodiesel",
            "high_power_biodiesel" to "biodiesel", "concrete" to "concrete", "herbicide" to "herbicide",
            "redstone_acid" to "redstone_acid", "acetaldehyde" to "acetaldehyde", "phenolic_resin" to "resin")
            .mapKeys { "immersiveengineering:" + it.key }.mapValues { (_, texture) ->
                NeoForgeFluidContainerModels.Fluid("immersiveengineering:block/fluid/${texture}_still", RGBAColor(255, 255, 255, 255))
            })
}
