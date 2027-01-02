/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks

/** Native processing pages query live handles. Neither the pages nor the mesh retain plugin callbacks. */
object JeiResourceRenderers {
    interface Provider {
        fun draw(quantity: ResourceQuantity): JeiPresentation.Frame?
        fun tooltip(quantity: ResourceQuantity, advanced: Boolean): List<String>?
    }
    private val sources = PublishedCallbacks<ResourceLocation, Provider>("jei-materials", ResourceLocation::class.java, 16)

    fun register(owner: ResourceLocation, provider: Provider): AutoCloseable {
        val drawing = RecipeCallback("jei/draw/$owner")
        val hover = RecipeCallback("jei/hover/$owner")
        return sources.register(owner, object : Provider {
            override fun draw(quantity: ResourceQuantity) = drawing.run(null) { provider.draw(quantity) }
            override fun tooltip(quantity: ResourceQuantity, advanced: Boolean) = hover.run(null) {
                provider.tooltip(quantity, advanced)?.also { lines ->
                    require(lines.size <= 64 && lines.all { it.length <= 2048 } && lines.sumOf { it.length } <= 8192)
                }?.toList()
            }
        })
    }

    fun draw(quantity: ResourceQuantity): JeiPresentation.Frame? =
        sources.snapshot().firstNotNullOfOrNull { handle -> handle.invoke { it.draw(quantity) } }

    fun tooltip(quantity: ResourceQuantity, advanced: Boolean): List<String>? =
        sources.snapshot().firstNotNullOfOrNull { handle -> handle.invoke { it.tooltip(quantity, advanced) } }
}
