/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */


package de.bixilon.minosoft.modding.api.item

import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks

/** A hovered, occupied slot. No retained item stack or predicted inventory mutation. */
data class InventorySlot(
    val containerId: Int,
    val containerType: ResourceLocation,
    val slot: Int,
    val item: ResourceLocation,
    val count: Int,
)

/** Registration order resolves collisions among applicable actions. Close the handle on unload. */
object InventoryActions {
    private class Action(
        val key: KeyCodes,
        val label: String,
        val applies: (InventorySlot) -> Boolean,
        val run: (GUIRenderer, InventorySlot) -> Unit,
    )

    private val actions = PublishedCallbacks<ResourceLocation, Action>("inventory-actions", ResourceLocation::class.java, 128)

    fun register(
        id: ResourceLocation,
        key: KeyCodes,
        label: String,
        applies: (InventorySlot) -> Boolean = { true },
        run: (GUIRenderer, InventorySlot) -> Unit,
    ): AutoCloseable {
        require(id.toString().length <= 256 && label.isNotBlank() && label.length <= 48 && label.none { it.isISOControl() })
        require(key in KeyCodes.KEY_A..KeyCodes.KEY_Z && key !in setOf(KeyCodes.KEY_E, KeyCodes.KEY_F, KeyCodes.KEY_Q)) {
            "Use a letter that is not reserved for inventory, offhand or drop"
        }
        return actions.register(id, Action(key, label, applies, run))
    }

    internal fun hints(slot: InventorySlot, defaults: Map<KeyCodes, String> = emptyMap()): List<String> {
        val hints = linkedMapOf<KeyCodes, String>()
        for (handle in actions.snapshot()) {
            handle.invoke { action ->
                if (action.key !in hints && action.applies(slot)) {
                    hints[action.key] = action.key.name.removePrefix("KEY_") + " · " + action.label
                }
            }
            if (hints.size == 6) break
        }
        for ((key, label) in defaults) {
            if (hints.size == 6) break
            hints.putIfAbsent(key, key.name.removePrefix("KEY_") + " · " + label)
        }
        return hints.values.toList()
    }

    internal fun dispatch(renderer: GUIRenderer, slot: InventorySlot, key: KeyCodes): Boolean {
        for (handle in actions.snapshot()) {
            val handled = handle.invoke { action ->
                if (action.key != key || !action.applies(slot)) return@invoke false
                action.run(renderer, slot)
                true
            }
            if (handled == true) return true
        }
        return false
    }
}
