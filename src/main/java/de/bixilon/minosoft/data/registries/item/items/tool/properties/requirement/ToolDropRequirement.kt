/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.registries.item.items.tool.properties.requirement

/** Optional explicit drop requirement, preserving the existing ToolRequirement ABI. */
interface ToolDropRequirement : ToolRequirement {
    val requiresCorrectToolForDrops: Boolean
}

fun ToolRequirement.requiresToolForDrops(): Boolean =
    (this as? ToolDropRequirement)?.requiresCorrectToolForDrops ?: (this !is HandBreakable)
