/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModInventoryEntry
import de.bixilon.minosoft.modding.api.ModPackInventorySnapshot

internal object FabricPackInventory {
    fun snapshot(report: FabricPackReport): ModPackInventorySnapshot {
        val entries = report.mods.flatMap { probe ->
            val availability = when {
                !probe.activatable -> ModAvailability.BLOCKED
                probe.functionality.any { it.status != FabricFunctionalityStatus.MAPPED } -> ModAvailability.PARTIAL
                else -> ModAvailability.ADAPTED
            }
            (listOf(probe.metadata) + probe.nestedMods).map { metadata ->
                ModInventoryEntry(metadata.id, metadata.name, metadata.version, availability,
                    if (metadata === probe.metadata) probe.dependencyIssues.take(8) else listOf("Included with ${probe.metadata.name}."))
            }
        }.distinctBy { it.id }
        return ModPackInventorySnapshot(report.pack.id, report.pack.name, "Fabric", report.stackFingerprint, entries)
    }
}
