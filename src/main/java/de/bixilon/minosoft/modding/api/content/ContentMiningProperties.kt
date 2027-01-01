/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.content

/** Source-normalized mining facts; tool suitability uses the session's ordinary block tags. */
data class ContentMiningProperties(val hardness: Float, val requiresCorrectToolForDrops: Boolean) {
    init {
        require(hardness.isFinite() && (hardness == -1f || hardness in 0f..1_000_000f)) { "Invalid content block hardness" }
    }
}
