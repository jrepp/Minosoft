/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Recipe

/** Source-owned declarations; the engine only consumes normalized shared recipes. */
interface ImmersiveEngineeringRecipeDeclarations {
    val requiresWireValidation: Boolean get() = false
    fun contains(id: ResourceLocation?,type: ResourceLocation): Boolean
    fun restore(id: ResourceLocation,type: ResourceLocation,recipe: Recipe): Recipe
    fun validateWire(id: ResourceLocation,type: ResourceLocation,body: ByteArray) {}
}
