/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** A stored type is a virtual reference, never an ordinary inventory slot or a mutable stack. */
data class MachineStoredItem(val key:String?,val item:ResourceLocation,val metadata:ImmutableNbtCompound,
    val count:Long,val maximumStackSize:Int) {
    init {
        require(key==null || key.length in 1..128 && key.none {it.isISOControl()})
        require(count>0L && maximumStackSize in 1..65535)
    }
}

class MachineItemCatalogState(items:List<MachineStoredItem>,val capacity:Long,val typeCapacity:Int) {
    val items:List<MachineStoredItem>
    val totalItems:Long
    init {
        require(capacity>=0L && typeCapacity>=0 && items.size<=65536 && items.size<=typeCapacity)
        require(items.mapNotNull {it.key}.distinct().size==items.count {it.key!=null})
        require(items.map {it.item to it.metadata}.distinct().size==items.size)
        var total=0L;for(item in items)total=Math.addExact(total,item.count)
        require(total<=capacity);totalItems=total;this.items=java.util.List.copyOf(items)
    }
}
