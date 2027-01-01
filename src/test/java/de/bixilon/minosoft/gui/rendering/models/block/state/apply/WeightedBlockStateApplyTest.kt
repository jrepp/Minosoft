/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class WeightedBlockStateApplyTest {
    @Test
    fun `failed model alternatives do not leave null holes in the weighted renderer`() {
        val missing = SingleBlockStateApply(BlockModel(elements = null, textures = null))
        val valid = SingleBlockStateApply(BlockModel(elements = emptyList(), textures = null))
        val apply = WeightedBlockStateApply(listOf(WeightedBlockStateApply.WeightedApply(3, missing), WeightedBlockStateApply.WeightedApply(2, valid)))
        val render = requireNotNull(apply.bake())
        assertEquals(1, render.models.size)
        assertEquals(2, render.totalWeight)
        assertSame(render, apply.bake())
        for (direction in Directions) assertNull(render.getProperties(direction))
        assertNull(WeightedBlockStateApply(listOf(WeightedBlockStateApply.WeightedApply(1, missing))).bake())
    }
}
