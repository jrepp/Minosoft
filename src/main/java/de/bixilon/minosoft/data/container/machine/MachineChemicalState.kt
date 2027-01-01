/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** A chemical domain and identity, distinct from fluids and electrical energy. */
data class MachineChemicalState(
    val id: String,
    val domain: ResourceLocation,
    val chemical: ResourceLocation?,
    val amount: Long,
    val capacity: Long,
) {
    init {
        require(ID_PATTERN.matches(id))
        require(capacity>0 && amount in 0..capacity)
        require(chemical!=null || amount==0L)
    }
    private companion object { val ID_PATTERN=Regex("[a-z0-9][a-z0-9_.-]{0,127}") }
}

/** Source-independent policy for deliberate resource disposal. */
enum class MachineResourceDisposalMode { RETAIN, EXCESS, ALL }
