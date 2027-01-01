/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.slots.DefaultSlotType
import de.bixilon.minosoft.data.container.slots.RemoveOnlySlotType
import de.bixilon.minosoft.data.nbt.ImmutableNbtCompound
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

class MachineVirtualInventoryIntegrationTest {
    @Test fun `zero inventory configuration menus do not mirror or mutate the player inventory`() {
        IT.VERSION;val session=createSession(version="1.20.4")
        val item=ItemStack(requireNotNull(session.registries.item[ResourceLocation.of("minecraft:stone")]),count=17)
        session.player.items.inventory.items[36]=item
        val layout=MachineLayout(0,emptyList(),playerSlots=0)
        val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:configuration"),layout),null,1,layout)
        assertTrue(container.items.slots.isEmpty());assertTrue(container.sections.isEmpty());assertNull(container.getSlotType(0))
        container.items.clear();assertSame(session.player.items.inventory.items[36],item)
        for(target in de.bixilon.minosoft.data.container.actions.types.SlotSwapContainerAction.SwapTargets.entries)assertNull(container.getSlotSwap(target))
        expectThrows(IllegalArgumentException::class.java){MachineLayout(0,emptyList(),playerSlots=1)}
    }
    @Test fun `only the selected crafting grid accepts input and permitted outputs`() {
        IT.VERSION;val session=createSession(version="1.20.4");var selected:Int?=null
        val mutable=MutableList(9){it};val first=MachineCraftingWindow(0,mutable,9);mutable.clear();assertEquals(first.inputs,(0..8).toList())
        val control=object:MachineCraftingControl {
            override val windows=listOf(first,MachineCraftingWindow(1,(10..18).toList(),19),MachineCraftingWindow(2,(20..28).toList(),29))
            override fun selected(container:MachineContainer)=selected
            override fun select(container:MachineContainer,window:Int?):Boolean {if(window!=null && windows.none {it.id==window})return false;selected=window;return true}
            override fun clear(container:MachineContainer,toInventory:Boolean)=false
        }
        val layout=MachineLayout(30,emptyList());val container=MachineContainer(session,MachineContainer.type(ResourceLocation.of("test:virtual_crafting"),layout),null,1,layout,craftingControl=control)
        assertNull(container.getSlotType(0));assertNull(container.getSlotType(9));assertSame(container.getSlotType(30),DefaultSlotType)
        assertTrue(control.select(container,0));assertSame(container.getSlotType(0),DefaultSlotType);assertNull(container.getSlotType(9));assertNull(container.getSlotType(10))
        val permissions=mutableMapOf(0 to true,1 to false,2 to true);val crafting=MachineCraftingState(permissions);permissions.clear();container.machineState.update(MachineScreenSnapshot(1,crafting=crafting))
        assertSame(container.getSlotType(9),RemoveOnlySlotType);assertTrue(container.sections.any {9 in it})
        assertTrue(control.select(container,1));assertNull(container.getSlotType(0));assertNull(container.getSlotType(9));assertSame(container.getSlotType(10),DefaultSlotType);assertNull(container.getSlotType(19));assertTrue(container.sections.none {9 in it})
        assertTrue(control.select(container,2));assertSame(container.getSlotType(29),RemoveOnlySlotType);assertFalse(control.select(container,3));assertTrue(control.select(container,null));assertNull(container.getSlotType(29))
        expectThrows(IllegalArgumentException::class.java){MachineCraftingWindow(0,List(9){0},9)}
    }
    @Test fun `virtual catalogs preserve exact large quantities immutable metadata and distinct keys`() {
        val item=ResourceLocation.of("minecraft:stone");val bytes=intArrayOf(1,2,3);val metadata=ImmutableNbtCompound(mapOf("fixture" to bytes));bytes[0]=99
        val stored=MachineStoredItem("opaque",item,metadata,Long.MAX_VALUE,64)
        val items=mutableListOf(stored);val state=MachineItemCatalogState(items,Long.MAX_VALUE,128);items.clear()
        assertEquals(state.totalItems,Long.MAX_VALUE);assertEquals(state.items,listOf(stored));assertEquals(state.items[0].metadata.snapshot()["fixture"] as IntArray,intArrayOf(1,2,3))
        expectThrows(IllegalArgumentException::class.java){MachineItemCatalogState(listOf(stored),Long.MAX_VALUE-1,128)}
        expectThrows(IllegalArgumentException::class.java){MachineItemCatalogState(listOf(stored),Long.MAX_VALUE,0)}
        expectThrows(IllegalArgumentException::class.java){MachineItemCatalogState(listOf(stored,stored.copy(count=1)),Long.MAX_VALUE,128)}
        expectThrows(IllegalArgumentException::class.java){MachineStoredItem("",item,metadata,1,64)}
        expectThrows(IllegalArgumentException::class.java){MachineStoredItem(null,item,metadata,0,64)}
        val other=stored.copy(key="other",metadata=ImmutableNbtCompound(emptyMap()),count=1)
        expectThrows(ArithmeticException::class.java){MachineItemCatalogState(listOf(stored,other),Long.MAX_VALUE,128)}
    }
}
