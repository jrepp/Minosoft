/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelLighting
import de.bixilon.minosoft.data.direction.Directions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith

class NeoForgeElementLightingTest {
    private fun element(extra: Any) = mapOf("from" to listOf(0,0,0),"to" to listOf(16,16,16),"neoforge_data" to extra,"faces" to mapOf("up" to mapOf("texture" to "#body")))
    @Test fun `source surface data becomes native face lighting before parsing`() {
        val normalized = NeoForgeElementLighting.element(element(mapOf("block_light" to 15,"sky_light" to 7,"ambient_occlusion" to false)))
        assertFalse(normalized.containsKey("neoforge_data"))
        val face = requireNotNull(ModelElement.deserialize(normalized)).faces.getValue(Directions.UP)
        assertEquals(ModelLighting(15,7,false),face.lighting)
    }
    @Test fun `explicit face surface replaces the element defaults and unsupported fields reject`() {
        val source = element(mapOf("block_light" to 15)) + ("faces" to mapOf("up" to mapOf("texture" to "#body","neoforge_data" to mapOf("sky_light" to 8))))
        assertEquals(ModelLighting(0,8),requireNotNull(ModelElement.deserialize(NeoForgeElementLighting.element(source))).faces.getValue(Directions.UP).lighting)
        for(extra in listOf(mapOf("block_light" to -1),mapOf("sky_light" to 16),mapOf("color" to "ff000000"),mapOf("layers" to emptyMap<String,Any>()))) assertFailsWith<IllegalArgumentException> { NeoForgeElementLighting.element(element(extra)) }
    }
}
