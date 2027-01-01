/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.container.stack.ItemStack

/** Generation-owned requests; ghost item references never consume the actor's carried stack. */
interface MachineItemRoutingControl {
    enum class Move { UP, DOWN, FIRST, LAST }
    fun acceptsPattern(kind: MachineItemRule.Pattern.Kind,value: String): Boolean
    fun fromStack(container: MachineContainer,stack: ItemStack,fuzzy: Boolean): MachineItemRule.Item
    fun add(container: MachineContainer,filter: MachineItemFilter): Boolean
    fun edit(container: MachineContainer,index: Int,expected: MachineItemFilter,replacement: MachineItemFilter?): Boolean
    fun move(container: MachineContainer,index: Int,expected: MachineItemFilter,direction: Move): Boolean
    fun toggleUnfiltered(container: MachineContainer): Boolean
    fun toggleRoundRobin(container: MachineContainer): Boolean
}
