/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import java.util.UUID

/** Loader-independent identity of a named shared resource group. Authority owns membership and contents. */
data class MachineFrequencyIdentity(val name: String,val mode: MachineAccessMode,val owner: UUID?) {
    init {require(name.length in 1..128 && name.none {it.isISOControl()})}
}

data class MachineFrequency(val identity: MachineFrequencyIdentity,val ownerName: String,val color: Int?,
    val items: MachineGaugeState,val types: MachineGaugeState) {
    init {require(ownerName.length<=38 && ownerName.none {it.isISOControl()});require(color==null || color in 0..0xffffff)}
}

/** Immutable, separately acknowledged selection and advertised lists, including empty initialized lists. */
class MachineFrequencyState(val selected: MachineFrequency?,public: List<MachineFrequency>,privateFrequencies: List<MachineFrequency>,trusted: List<MachineFrequency>) {
    private val lists: Map<MachineAccessMode,List<MachineFrequency>>
    init {
        val source=mapOf(MachineAccessMode.PUBLIC to public,MachineAccessMode.PRIVATE to privateFrequencies,MachineAccessMode.TRUSTED to trusted)
        require(source.values.all {it.size<=1024})
        lists=source.mapValues { (mode,rows) ->
            require(rows.all {it.identity.mode==mode} && rows.map {it.identity}.distinct().size==rows.size)
            java.util.List.copyOf(rows)
        }
    }
    fun options(mode: MachineAccessMode)=lists.getValue(mode)
    fun contains(identity: MachineFrequencyIdentity)=selected?.identity==identity || options(identity.mode).any {it.identity==identity}
}
