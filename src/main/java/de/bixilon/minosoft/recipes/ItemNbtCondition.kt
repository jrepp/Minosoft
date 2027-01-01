/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes

/** Exact versus subset NBT matching is retained independently of representative display stacks. */
data class ItemNbtCondition(
    val tag: Map<String, Any>?,
    val attachments: Map<String, Any>?,
    val strict: Boolean,
)
