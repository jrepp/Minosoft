/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import de.bixilon.minosoft.data.direction.Directions
import kotlin.test.*

class ModelItemViewsTest {
    @Test fun `native view choices are copied and ordinary inheritance retains or replaces them`() {
        val base=ItemModel(textures=mapOf("layer0" to "test:base"))
        val left=ItemModel(textures=mapOf("layer0" to "test:left"))
        val choices=mutableMapOf(DisplayPositions.FIRST_PERSON_LEFT_HAND to left)
        val views=ModelItemViews(base,choices);choices.clear()
        assertSame(views.views[DisplayPositions.FIRST_PERSON_LEFT_HAND],left)
        assertFails { (views.views as MutableMap).clear() }
        val parent=ItemModel(textures=emptyMap(),views=views)
        assertSame(ItemModel.deserialize(parent,emptyMap()).views,views)
        assertNull(ItemModel.deserialize(parent,mapOf("elements" to emptyList<Any>())).views)
        assertFails { ItemModel.deserialize(parent,mapOf(ModelItemViews.FIELD to mapOf("base" to emptyMap<String,Any>(),"views" to emptyMap<String,Any>()),"elements" to emptyList<Any>())) }
        assertFails { ModelItemViews.read(mapOf("base" to emptyMap<String,Any>(),"views" to mapOf("unknown" to emptyMap<String,Any>()))) { base } }
    }
    @Test fun `view graphs bound recursion and aggregate explicit geometry before preparation`() {
        val quad=ModelQuad(List(4) { ModelQuad.Vertex(0f,0f,0f,0f,0f,0f,0f,1f) },"test:material",Directions.SOUTH)
        val dense=ItemModel(textures=emptyMap(),quads=List(4096) { quad })
        val twice=ItemModel(textures=emptyMap(),views=ModelItemViews(dense,mapOf(DisplayPositions.GUI to dense)))
        assertFails { ModelItemViews(dense,DisplayPositions.VALUES.associateWith { twice }) }
        var model=ItemModel(textures=mapOf("layer0" to "test:base"))
        assertFails { repeat(40) { model=ItemModel(textures=emptyMap(),views=ModelItemViews(model,emptyMap())) } }
    }
}
