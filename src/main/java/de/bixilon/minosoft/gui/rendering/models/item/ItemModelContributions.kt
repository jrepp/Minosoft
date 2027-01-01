/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Prepared on the texture-loading path, baked after texture upload. */
data class ItemModelContribution(val prototype: ItemModelPrototype, val complete: Boolean)

/** Source-owned preparation; callbacks run outside the registration lock. */
object ItemModelContributions {
    private class Entry(val owner: String, val callback: QuiescentCallback<(RenderContext, ItemModel) -> ItemModelContribution?>)
    private val publication = ContributionPublication.shared
    private val entries = publication.registry("item-models", ResourceLocation::class.java, Entry::class.java, 4096) {
        IllegalArgumentException("Duplicate item model contribution: $it")
    }

    fun register(owner: String, id: ResourceLocation, prepare: (RenderContext, ItemModel) -> ItemModelContribution?): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256)
        val entry = Entry(owner, QuiescentCallback(prepare))
        return entries.register(id, entry, entry.callback::close)
    }

    fun contains(id: ResourceLocation): Boolean = contains(id, publication.view())
    fun contains(id: ResourceLocation, view: ContributionPublication.View): Boolean = entries.get(id, view) != null

    fun prepare(id: ResourceLocation, context: RenderContext, model: ItemModel): ItemModelContribution? {
        val entry = entries.get(id) ?: return null
        return entry.callback.invoke { it(context, model) }
    }
}
