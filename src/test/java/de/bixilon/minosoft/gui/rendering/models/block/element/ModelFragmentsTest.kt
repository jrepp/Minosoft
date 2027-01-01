/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import kotlin.test.*

class ModelFragmentsTest {
    private fun quad() = ModelQuad(listOf(
        ModelQuad.Vertex(0f,0f,0f,0f,0f,0f,0f,1f),ModelQuad.Vertex(0f,1f,0f,0f,1f,0f,0f,1f),
        ModelQuad.Vertex(2f,1f,0f,1f,1f,0f,0f,1f),ModelQuad.Vertex(2f,0f,0f,1f,0f,0f,0f,1f)),"test:block/face",Directions.SOUTH)
    @Test fun `native fragments detach validate and preserve full item geometry through inheritance`() {
        val at=ModelFragments.Cell(0,0,0);val source=mutableListOf(quad());val input=mutableMapOf(at to source)
        val parts=ModelFragments(input);source.clear();input.clear()
        assertEquals(parts.parts.getValue(at).size,1)
        assertFails { (parts.parts as MutableMap).clear() }
        assertFails { (parts.parts.getValue(at) as MutableList).clear() }
        val parsed=ModelFragments.read(parts.json());assertEquals(parsed.parts.keys,parts.parts.keys)
        val data=mapOf(ModelQuad.FIELD to listOf(quad().json()),ModelFragments.FIELD to parts.json())
        val model=BlockModel.deserialize(null,data);assertTrue(model.hasGeometry)
        assertSame(BlockModel.deserialize(model,emptyMap()).fragments,model.fragments)
        assertNull(BlockModel.deserialize(model,mapOf(ModelQuad.FIELD to emptyList<Any>())).fragments)
        val item=ItemModel.deserialize(null,data)
        assertSame(ItemModel.deserialize(item,emptyMap()).fragments,item.fragments)
        assertNull(ItemModel.deserialize(item,mapOf("elements" to emptyList<Any>())).fragments)
        assertFails { ModelFragments.read(parts.json()+parts.json()) }
        assertFails { ModelFragments.read(listOf(mapOf("cell" to listOf(.5,0,0),"quads" to emptyList<Any>()))) }
        assertFails { ModelFragments.read(listOf(mapOf("cell" to listOf(17,0,0),"quads" to emptyList<Any>()))) }
        assertFails { BlockModel.deserialize(null,data+mapOf(ModelPartVariants.FIELD to emptyMap<String,Any>())) }
        val inherited=BlockModel.deserialize(BlockModel(elements=emptyList(),textures=null),mapOf(ModelFragments.FIELD to parts.json()))
        assertNotNull(inherited.elements);assertNotNull(inherited.fragments)
        assertFails { BlockModel.deserialize(null,mapOf(ModelFragments.FIELD to parts.json())) }
        assertFails { ModelFragments(emptyMap()) }
    }
    @Test fun `partition keeps boundary surfaces single owned preserves UV and clumps absent cells`() {
        val cells=listOf(ModelFragments.Cell(0,0,0),ModelFragments.Cell(1,0,0))
        val split=QuadCellSplitter.split(listOf(quad()),cells)
        assertEquals(split.parts.values.sumOf { it.size },2)
        val left=split.parts.getValue(cells[0]).single();val right=split.parts.getValue(cells[1]).single()
        assertEquals(left.vertices.maxOf { it.x },1f);assertEquals(left.vertices.maxOf { it.u },.5f)
        assertEquals(right.vertices.minOf { it.x },0f);assertEquals(right.vertices.minOf { it.u },.5f)
        val clumped=QuadCellSplitter.split(listOf(quad()),listOf(cells[0]))
        assertEquals(clumped.parts.getValue(cells[0]).maxOf { it.vertices.maxOf { v -> v.x } },2f)
        assertFails { QuadCellSplitter.split(listOf(quad()),emptyList()) }
        assertFails { QuadCellSplitter.split(listOf(quad()),listOf(cells[0],cells[0])) }
        assertFails { QuadCellSplitter.split(List(4097) { quad() },cells) }
    }
}
