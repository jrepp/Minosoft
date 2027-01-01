/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import de.bixilon.minosoft.modding.api.ModVersionRequirement

internal object AnyModVersionRequirement : ModVersionRequirement {
    override val expression = "*"
    override fun accepts(version: String): Boolean = version.isNotBlank() && version.length <= 1024
}
