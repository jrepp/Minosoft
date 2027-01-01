/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api

import java.util.List.copyOf
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication

enum class ModAvailability { ADAPTED, PARTIAL, BLOCKED }

data class ModInventoryEntry(
    val id: String,
    val name: String,
    val version: String,
    val availability: ModAvailability,
    val notes: List<String> = emptyList(),
)

data class ModPackInventorySnapshot(
    val id: String,
    val name: String,
    val sourceName: String,
    val fingerprint: String,
    val mods: List<ModInventoryEntry>,
)

/** One active external pack, normalized at its source edge and owned by its activation scope. */
object ModPackInventory {
    private val publication = ContributionPublication.shared
    private val active = publication.registry("pack-inventory", String::class.java, ModPackInventorySnapshot::class.java, 1) {
        IllegalStateException("An external pack inventory is already active")
    }
    fun current(): ModPackInventorySnapshot? = current(publication.view())
    fun current(view: ContributionPublication.View): ModPackInventorySnapshot? = active.get("active", view)

    fun register(candidate: ModPackInventorySnapshot): AutoCloseable {
        require(candidate.id.matches(ID) && candidate.name.length in 1..512)
        require(candidate.sourceName.length in 1..64 && candidate.fingerprint.matches(HASH))
        require(candidate.mods.size in 1..4096)
        val ids = hashSetOf<String>()
        val mods = candidate.mods.map { entry ->
            require(entry.id.matches(ID) && ids.add(entry.id)) { "Duplicate or invalid inventory mod identity" }
            require(entry.name.length in 1..512 && entry.version.length in 1..1024)
            require(entry.notes.size <= 8 && entry.notes.all { it.length in 1..512 })
            entry.copy(notes = copyOf(entry.notes))
        }
        return active.register("active", candidate.copy(mods = copyOf(mods)))
    }

    private val ID = "[a-z][a-z0-9_.-]{0,127}".toRegex()
    private val HASH = "[a-f0-9]{64}".toRegex()
}
