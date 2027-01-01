/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ModelLightingTest {
    @Test fun `minimum channels preserve stronger incoming light independently`() {
        for(block in 0..15) for(sky in 0..15) {
            val lighting = ModelLighting(block,sky)
            for(raw in 0..255) assertEquals(maxOf(raw and 15,block) or (maxOf(raw ushr 4,sky) shl 4),lighting.apply(raw))
        }
    }
    @Test fun `native lighting declarations reject invalid channels and types before narrowing`() {
        for(bad in listOf(-1,16,1.5,"15",Long.MAX_VALUE)) {
            assertFailsWith<IllegalArgumentException> { ModelLighting.read(mapOf("block" to bad)) }
            assertFailsWith<IllegalArgumentException> { ModelLighting.read(mapOf("sky" to bad)) }
        }
        assertFailsWith<IllegalArgumentException> { ModelLighting.read(mapOf("ambient_occlusion" to 0)) }
        assertFailsWith<IllegalArgumentException> { ModelLighting.read(mapOf("unknown" to true)) }
        assertEquals(ModelLighting(15,3,false),ModelLighting.read(mapOf("block" to 15,"sky" to 3,"ambient_occlusion" to false)))
    }
}
