/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import kotlin.test.*

class ModelAssemblyTest {
    @Test fun `native assemblies preserve immutable names pass ordering inheritance and replacement`() {
        val child=BlockModel(elements=emptyList(),textures=null)
        val names=linkedMapOf("first" to child,"second" to child);val order=mutableListOf("second","first","second")
        val assembly=ModelAssembly(names,order);names.clear();order.clear()
        assertEquals(assembly.children.keys.toList(),listOf("first","second"));assertEquals(assembly.itemOrder,listOf("second","first","second"))
        assertFails { (assembly.children as MutableMap).clear() };assertFails { (assembly.itemOrder as MutableList).clear() }
        val data=mapOf(ModelAssembly.FIELD to mapOf("children" to mapOf("first" to mapOf("elements" to emptyList<Any>())),"item_order" to listOf("first")))
        val block=BlockModel.deserialize(null,data);assertTrue(block.hasGeometry)
        assertSame(BlockModel.deserialize(block,emptyMap()).assembly,block.assembly)
        assertNull(BlockModel.deserialize(block,mapOf("elements" to emptyList<Any>())).assembly)
        val item=ItemModel.deserialize(null,data);assertTrue(item.hasGeometry)
        assertSame(ItemModel.deserialize(item,emptyMap()).assembly,item.assembly)
        assertFails { ModelAssembly(mapOf("x" to child),listOf("absent")) }
        assertFails { ModelAssembly((0..64).associate { "c$it" to child },emptyList()) }
        assertFails { ModelAssembly(mapOf("x" to child),List(257) { "x" }) }
        var nested=child
        assertFails { repeat(40) { nested=BlockModel(elements=null,textures=null,assembly=ModelAssembly(mapOf("next" to nested),listOf("next"))) } }
    }
    @Test fun `native orientation uses centered XYZ composition and detached bounded inputs`() {
        val origin=mutableListOf(.5f,.5f,.5f);val rotation=mutableListOf(45f,0f,-45f)
        val transform=ModelOrientation(origin,rotation);origin[0]=99f;rotation[0]=0f
        val positions=FloatArray(12) { if(it%3==0) 1f else 0f };transform.apply(positions)
        assertEquals(positions[0],.5f,.00001f);assertEquals(positions[1],.3535534f,.00001f);assertEquals(positions[2],-.3535534f,.00001f)
        val parsed=ModelOrientation.read(mapOf("origin" to listOf(.5,.5,.5),"degrees" to listOf(45,0,-45)))
        val copy=FloatArray(12) { if(it%3==0) 1f else 0f };parsed.apply(copy);assertContentEquals(copy,positions)
        assertFails { ModelOrientation(listOf(0f,0f,0f),listOf(Float.NaN,0f,0f)) }
        assertFails { ModelOrientation.read(mapOf("origin" to listOf(0,0),"degrees" to listOf(0,0,0))) }
        assertFails { ModelOrientation.read(mapOf("origin" to listOf(0,0,0),"degrees" to listOf(361,0,0))) }
    }
}
