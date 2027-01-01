/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Shared authoritative upgrade counts. Source ordinal and subscription identities stay outside the model. */
data class MachineUpgradeEntry(val id: ResourceLocation, val installed: Int, val maximum: Int) {
    init { require(maximum in 1..64 && installed in 0..maximum) { "Invalid machine upgrade count." } }
}

class MachineUpgradesState(entries: List<MachineUpgradeEntry>, val progress: MachineGaugeState) {
    val entries: List<MachineUpgradeEntry> = java.util.Collections.unmodifiableList(entries.toList())
    init {
        require(progress.capacity.signum() > 0) { "Progress duration must be positive." }
        require(this.entries.size in 1..16 && this.entries.map { it.id }.distinct().size == this.entries.size) { "Invalid machine upgrade inventory." }
    }
}

/** Native screens request source-authoritative actions through the current container owner. */
interface MachineUpgradeControl {
    val inputSlot: Int
    val outputSlot: Int
    fun open(container: MachineContainer): Boolean
    fun pending(container: MachineContainer): Boolean
    fun remove(container: MachineContainer, upgrade: ResourceLocation, all: Boolean): Boolean
}
