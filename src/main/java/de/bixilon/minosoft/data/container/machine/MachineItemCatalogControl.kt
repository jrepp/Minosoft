/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

/** Owned virtual-storage requests. Source controls resolve opaque keys and preserve cursor authority. */
interface MachineItemCatalogControl {
    fun refresh(container:MachineContainer):Boolean
    fun take(container:MachineContainer,key:String,count:Int):Boolean
    fun takeIntoInventory(container:MachineContainer,key:String):Boolean
    fun deposit(container:MachineContainer,count:Int):Boolean
    fun toggleQuickMoveTarget(container:MachineContainer):Boolean
}
