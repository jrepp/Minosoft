/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.gui.rendering.system.base.texture.array

import kotlin.test.*

class StaticTextureArrayPagingTest {
    @Test fun `pages preserve every source layer and original bucket while respecting GPU and packed sampler limits`() {
        for (layers in listOf(1, 17, 2048)) {
            val counts = intArrayOf(layers * 2 + 1, 0, layers, layers + 1)
            val plan = StaticTextureArrayPaging.plan(counts, layers, 8)
            assertEquals(plan.size, 7)
            for ((bucket, count) in counts.withIndex()) {
                val selected = plan.filter { it.bucket == bucket }
                assertEquals(selected.sumOf { it.count }, count)
                assertEquals(selected.flatMap { (it.first until it.first + it.count).toList() }, (0 until count).toList())
                assertTrue(selected.all { it.count in 0..layers })
            }
            assertEquals(plan.take(4).map { it.bucket }, listOf(0,1,2,3))
        }
        assertFailsWith<IllegalArgumentException> { StaticTextureArrayPaging.plan(intArrayOf(Int.MAX_VALUE), 1, 16) }
        assertFailsWith<IllegalArgumentException> { StaticTextureArrayPaging.plan(intArrayOf(4000), 2048, 1) }
        assertFailsWith<IllegalArgumentException> { StaticTextureArrayPaging.plan(intArrayOf(-1), 2048, 16) }
        assertFailsWith<IllegalArgumentException> { StaticTextureArrayPaging.plan(intArrayOf(1), 0, 16) }
    }
}
