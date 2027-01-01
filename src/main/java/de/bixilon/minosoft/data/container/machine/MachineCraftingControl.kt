/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

class MachineCraftingWindow(val id:Int,inputs:List<Int>,val output:Int) {
    val inputs:List<Int>
    init {
        require(id in 0..15 && inputs.size==9)
        this.inputs=java.util.List.copyOf(inputs)
        require(this.inputs.distinct().size==9 && this.inputs.all {it in 0..63})
        require(output in 0..63 && output !in this.inputs)
    }
}

/** Window selection is local presentation; all item/crafting results remain source-authoritative. */
interface MachineCraftingControl {
    val windows:List<MachineCraftingWindow>
    fun selected(container:MachineContainer):Int?
    fun select(container:MachineContainer,window:Int?):Boolean
    fun clear(container:MachineContainer,toInventory:Boolean):Boolean
}

class MachineCraftingState(permissions:Map<Int,Boolean>) {
    val permissions:Map<Int,Boolean>
    init {
        require(permissions.size<=16 && permissions.keys.all {it in 0..15})
        this.permissions=java.util.Map.copyOf(permissions)
    }
}
