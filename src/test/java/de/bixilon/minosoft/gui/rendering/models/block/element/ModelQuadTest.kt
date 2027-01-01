/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class ModelQuadTest {
    @Test fun `explicit native corners remain detached and retain normals texture references and face flags`() {
        val corners=MutableList(4) { ModelQuad.Vertex((it%2).toFloat(),(it/2).toFloat(),0f,0f,1f,0f,0f,1f) }
        val quad=ModelQuad(corners,"#surface",Directions.SOUTH,false,Directions.NORTH,1,de.bixilon.minosoft.data.text.formatting.color.RGBColor(204,204,204));corners.clear()
        assertEquals(quad.vertices.size,4);assertFails { (quad.vertices as MutableList).clear() }
        val parsed=ModelQuad.read(listOf(quad.json())).single()
        assertEquals(parsed.vertices,quad.vertices);assertEquals(parsed.texture,"#surface")
        assertEquals(parsed.tintIndex,1);assertEquals(parsed.color,quad.color);assertEquals(parsed.shade,false);assertEquals(parsed.cullFace,Directions.NORTH)
        assertEquals(ModelQuad(quad.vertices,"test:block/surface",Directions.SOUTH).textureKey(),"test:textures/block/surface.png")
        for(bad in listOf(quad.json()+mapOf("texture" to "test:../secret"),quad.json()+mapOf("shade" to 1),quad.json()+mapOf("color" to listOf(256,0,0)),quad.json()+mapOf("color" to listOf(1.5,0,0)),quad.json()+mapOf("unknown" to true),
            quad.json()+mapOf("vertices" to List(4) { listOf(Float.NaN,0f,0f,0f,0f,0f,0f,1f) }))) {
            assertFails { ModelQuad.read(listOf(bad)) }
        }
    }
    @Test fun `model JSON rejects ambiguous excessive and unsupported roots`() {
        assertFails { BlockModel.deserialize(null,ModelData.read("{\"minosoft:quads\":null}".byteInputStream())) }
        for(text in listOf("{\"parent\":\"a\",\"parent\":\"b\"}","[]","null"," ".repeat(ModelData.MAX_BYTES+1))) {
            assertFails { ModelData.read(text.byteInputStream()) }
        }
    }
}
