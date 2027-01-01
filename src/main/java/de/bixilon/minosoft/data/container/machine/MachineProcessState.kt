/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

/** A bounded independently progressing operation, independent of external tracker identities. */
data class MachineProcessState(val id: String, val progress: MachineGaugeState, val issues: Set<String> = emptySet()) {
    init {
        require(progress.capacity.signum() > 0) { "Progress duration must be positive." }
        require(ID.matches(id))
        require(issues.size <= 16 && issues.all(ID::matches))
    }

    private companion object { val ID = Regex("[a-z0-9][a-z0-9_.-]{0,127}") }
}

data class MachineProcessPlacement(val id: String, val x: Int, val y: Int) {
    init { require(Regex("[a-z0-9][a-z0-9_.-]{0,127}").matches(id)) }
}
