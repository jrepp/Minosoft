/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

/** Requests do not optimistically alter selection, lists, color or item capacities. */
interface MachineFrequencyControl {
    val maximumNameLength: Int
    fun acceptsName(name: String): Boolean
    fun setName(container: MachineContainer,name: String,mode: MachineAccessMode): Boolean
    fun select(container: MachineContainer,identity: MachineFrequencyIdentity): Boolean
    fun remove(container: MachineContainer,identity: MachineFrequencyIdentity): Boolean
    fun cycleColor(container: MachineContainer,reverse: Boolean=false): Boolean
}
