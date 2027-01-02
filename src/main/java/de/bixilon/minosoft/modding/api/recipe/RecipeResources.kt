/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks
import java.util.Collections

/** An unresolved tag is a separate reference, never a particular fluid or chemical. */
data class RecipeResource(val registry: ResourceLocation, val id: ResourceLocation, val tag: Boolean = false) {
    val name get() = (if (tag) "#" else "") + id
}

data class ResourceQuantity(val resource: RecipeResource, val amount: Long, val unit: ResourceLocation? = null) {
    init { require(amount > 0) }
    val label get() = "$amount ${(unit ?: resource.registry).path} ${resource.name}"
}

/** Alternatives occupy one slot, even when they require different quantities. */
class ResourceSlot(choices: List<ResourceQuantity>, val retained: Boolean = false, val chance: Double = 1.0) {
    init {
        require(choices.size in 1..4096)
        require(chance > 0.0 && chance <= 1.0)
    }
    val choices: List<ResourceQuantity> = Collections.unmodifiableList(ArrayList(choices))
    fun contains(key: RecipeResource) = choices.any { it.resource == key }
    fun displayed(key: RecipeResource?) = choices.firstOrNull { it.resource == key } ?: choices.first()
}

object RecipeResourceColors {
    private val sources = PublishedCallbacks<ResourceLocation, (RecipeResource) -> RGBAColor?>(
        "recipe-resource-colors", ResourceLocation::class.java, 32,
    )

    fun register(owner: ResourceLocation, color: (RecipeResource) -> RGBAColor?): AutoCloseable {
        val callback = RecipeCallback("colors/$owner")
        return sources.register(owner, { resource -> callback.run(null) { color(resource) } })
    }

    internal fun resolve(resource: RecipeResource): RGBAColor? {
        if (resource.tag) return null
        for (source in sources.snapshot()) source.invoke { it(resource) }?.let { return it }
        return null
    }
}
