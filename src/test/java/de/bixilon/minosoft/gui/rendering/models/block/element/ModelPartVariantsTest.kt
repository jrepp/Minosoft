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

class ModelPartVariantsTest {
    @Test fun `native alternatives retain inheritance clear explicit replacement and enforce aggregate budgets`() {
        val quad = ModelQuad(List(4) { ModelQuad.Vertex(0f,0f,0f,0f,0f,0f,1f,0f) },"#surface",Directions.UP)
        val alternatives = mutableListOf(listOf(quad),emptyList())
        val defaults = mutableListOf(1)
        val parts = ModelPartVariants(listOf(alternatives),defaults)
        alternatives.clear(); defaults[0] = 99
        assertEquals(parts.defaultQuads().size,0)
        assertEquals(parts.groups[0][0].size,1)
        assertFails { (parts.groups[0] as MutableList).clear() }
        val data = mapOf(ModelPartVariants.FIELD to parts.json())
        val parent = BlockModel.deserialize(null,data)
        assertTrue(parent.hasGeometry); assertSame(parent.parts,BlockModel.deserialize(parent,emptyMap()).parts)
        assertNull(BlockModel.deserialize(parent,mapOf(ModelQuad.FIELD to emptyList<Any>())).parts)
        assertNull(BlockModel.deserialize(parent,mapOf("elements" to emptyList<Any>())).parts)
        val item = ItemModel.deserialize(null,data)
        assertSame(item.parts,ItemModel.deserialize(item,emptyMap()).parts)
        assertEquals(ModelPartVariants.read(parts.json()).defaults,listOf(1))
        assertFails { ModelPartVariants.read(parts.json()+mapOf("defaults" to listOf(.5))) }
        assertFails { ModelPartVariants.read(parts.json()+mapOf("defaults" to listOf(2))) }
        assertFails { ModelPartVariants.read(parts.json()+mapOf("groups" to List(65) { emptyList<Any>() })) }
        assertFails { ModelPartVariants.read(parts.json()+mapOf("groups" to listOf(List(17) { emptyList<Any>() }))) }
        assertFails { ModelPartVariants.read(mapOf("groups" to listOf(listOf(List(4097) { quad.json() })),"defaults" to listOf(0))) }
    }
}
