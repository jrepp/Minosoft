/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Predicates describe authoritative rules. Engine screens do not execute or parse source match syntax. */
sealed interface MachineItemRule {
    data class Item(val item: ResourceLocation,val data: ImmutableNbtCompound,val fuzzy: Boolean=false) : MachineItemRule
    data class Pattern(val kind: Kind,val value: String) : MachineItemRule {
        enum class Kind { TAG, NAMESPACE }
        init {require(value.length in 1..128 && value.none {it.isISOControl()})}
    }
}

data class MachineItemFilter(val enabled: Boolean,val rule: MachineItemRule)

class MachineItemRoutingState(filters: List<MachineItemFilter>,val allowUnfiltered: Boolean,val roundRobin: Boolean?=null) {
    val filters: List<MachineItemFilter>
    init {require(filters.size<=256);this.filters=java.util.List.copyOf(filters)}
}
