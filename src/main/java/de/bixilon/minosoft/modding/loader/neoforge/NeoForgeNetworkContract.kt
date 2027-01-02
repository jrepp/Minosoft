/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog

/** Compose the exact installed source modules; optional helper transport is explicitly selected. */
object NeoForgeNetworkContract {
    fun offer(catalog: RemoteRegistryCatalog,referenceDeclarations: Boolean = false,referenceFood: Boolean = false): NeoForgeNetworkOffer {
        require(catalog.minecraft=="1.20.4" && catalog.loader=="neoforge" && catalog.loaderVersion=="20.4.253")
        if ("mekanism" !in catalog.mods) {
            val content = catalog.mods.keys - setOf("minecraft", "neoforge", "javafml")
            require(content.isNotEmpty() && content.all { it.startsWith("forge_") }) { "Unsupported NeoForge server contents: $content" }
            return NeoForgeRecoveryNetworkContract.offer()
        }
        require(catalog.mods["mekanism"]=="10.5.20")
        require(catalog.mods["mekanismgenerators"].let { it==null || it=="10.5.20" })
        require(catalog.mods["immersiveengineering"].let { it==null || it=="11.7.0-184" })
        var offer=MekanismNetworkContract.offer("mekanismgenerators" in catalog.mods)
        if("immersiveengineering" in catalog.mods) offer=ImmersiveEngineeringNetworkContract.offer(offer)
        if(referenceDeclarations) offer=NeoForgeRecipeDeclarationSync.offer(offer)
        if(referenceFood)offer=MekanismFoodRecipeSync.offer(offer)
        return offer
    }
}
