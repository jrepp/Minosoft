/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.registries.identified

/** Human-facing identity only. Registry, network and model lookups always use identifier. */
data class SourceIdentity(val id: ResourceLocation, val name: String)

interface SourceIdentified {
    val sourceIdentity: SourceIdentity?
}

val Identified.displayIdentifier: ResourceLocation get() = (this as? SourceIdentified)?.sourceIdentity?.id ?: identifier
val Identified.displayLabel: String? get() = (this as? SourceIdentified)?.sourceIdentity?.name
