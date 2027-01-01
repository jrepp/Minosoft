/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import java.util.UUID

enum class MachineAccessMode { PUBLIC, PRIVATE, TRUSTED }

/** Synchronized access information; server authority still decides whether a menu may open. */
class MachineAccessState(
    val owner: UUID?,
    val ownerName: String,
    val mode: MachineAccessMode,
    val overridden: Boolean,
    trustedPlayers: List<String>,
) {
    val trustedPlayers: List<String>
    init {
        require(ownerName.length <= 38 && trustedPlayers.size <= MAX_TRUSTED_PLAYERS)
        require(trustedPlayers.all { it.length <= 38 })
        this.trustedPlayers = java.util.List.copyOf(trustedPlayers)
    }
    fun canConfigure(actor: UUID): Boolean = owner != null && owner == actor
    companion object {const val MAX_TRUSTED_PLAYERS=1024}
}
