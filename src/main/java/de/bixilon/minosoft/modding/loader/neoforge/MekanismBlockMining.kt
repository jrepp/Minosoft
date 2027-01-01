/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.ContentMiningProperties

/** Pinned BlockTile and BlockEnergyCube constructor properties; unknown blocks remain unqualified. */
object MekanismBlockMining {
    fun properties(id: ResourceLocation): ContentMiningProperties? {
        if (id !in NeoForgeMachineAdapter.INTERACTIVE_MACHINES) return null
        return ContentMiningProperties(if (id.path.endsWith("_energy_cube")) 2f else 3.5f, true)
    }
}
