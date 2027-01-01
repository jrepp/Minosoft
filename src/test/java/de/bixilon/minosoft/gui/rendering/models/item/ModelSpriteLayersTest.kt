/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import de.bixilon.minosoft.data.direction.Directions
import kotlin.test.*

class ModelSpriteLayersTest {
    @Test fun `sprite descriptors detach bounded layers and preserve material inheritance until explicit geometry replaces them`() {
        val source=mutableListOf(ModelSpriteLayers.Layer("#mask","test:item/fluid"))
        val layers=ModelSpriteLayers(source,"test:item/particle");source.clear()
        assertEquals(layers.layers.size,1);assertFails { (layers.layers as MutableList).clear() }
        val data=mapOf(ModelSpriteLayers.FIELD to mapOf("layers" to listOf(mapOf("mask" to "#mask","texture" to "test:item/fluid","color" to listOf(1,2,3,128),"depth" to 1.002)),"flip" to true))
        val parent=ItemModel.deserialize(null,mapOf("textures" to mapOf("mask" to "test:item/mask"),"display" to mapOf("gui" to mapOf("scale" to listOf(.5,.5,.5)))))
        val item=ItemModel.deserialize(parent,data);assertTrue(item.hasGeometry)
        assertEquals(item.spriteLayers?.layers?.single()?.color?.alpha,128)
        assertEquals(item.textures,parent.textures);assertEquals(item.display,parent.display)
        assertSame(ItemModel.deserialize(item,emptyMap()).spriteLayers,item.spriteLayers)
        assertNull(ItemModel.deserialize(item,mapOf("elements" to emptyList<Any>())).spriteLayers)
        assertFails { ItemModel.deserialize(item,data+mapOf(ModelQuad.FIELD to emptyList<Any>())) }
        assertFails { ModelSpriteLayers(List(33) { layers.layers.single() }) }
        for(bad in listOf(mapOf("layers" to emptyList<Any>()),mapOf("layers" to listOf(mapOf("mask" to "test:../bad","texture" to "test:item/good"))),
            mapOf("layers" to listOf(mapOf("mask" to "#mask","texture" to "test:item/good","depth" to Double.NaN))),
            mapOf("layers" to listOf(mapOf("mask" to "#mask","texture" to "test:item/good","color" to listOf(0,0,0,256)))))) {
            assertFails { ModelSpriteLayers.read(bad) }
        }
    }
    @Test fun `pixel extrusion has front back and boundary walls without internal walls and keeps exact layer depths`() {
        val one=SpriteMaskGeometry.elements(1,1,booleanArrayOf(true)).single()
        assertEquals(one.faces.size,6);assertEquals(one.from.z,7.5f/16);assertEquals(one.to.z,8.5f/16)
        val pair=SpriteMaskGeometry.elements(2,1,booleanArrayOf(true,true),1.004f)
        assertEquals(pair.sumOf { it.faces.size },10)
        assertFalse(Directions.EAST in pair[0].faces);assertFalse(Directions.WEST in pair[1].faces)
        assertEquals(pair[0].from.z,.5f-1.004f/32f)
        assertTrue(SpriteMaskGeometry.elements(2,1,booleanArrayOf(false,false)).isEmpty())
        assertFails { SpriteMaskGeometry.elements(257,1,BooleanArray(257)) }
        assertFails { SpriteMaskGeometry.elements(2,2,BooleanArray(3)) }
        assertFails { SpriteMaskGeometry.elements(1,1,booleanArrayOf(true),Float.NaN) }
    }
}
