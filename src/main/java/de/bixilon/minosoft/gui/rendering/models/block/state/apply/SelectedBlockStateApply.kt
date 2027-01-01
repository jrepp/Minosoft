/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.SelectedBlockRender
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager

/** Bounded whole-model alternatives retain their own materials, light, transforms and particle textures. */
class SelectedBlockStateApply(variants: List<BlockStateApply>,private val select: (BlockEntity?)->Int,
    private val particleSelect: (BlockPosition)->Int = {0}) : BlockStateApply {
    init {require(variants.size in 1..16)}
    private val variants=java.util.List.copyOf(variants)
    private var baked: BlockRender?=null
    override fun load(textures: TextureManager) {for(variant in variants)variant.load(textures)}
    @Synchronized override fun bake(): BlockRender = baked ?: SelectedBlockRender(variants.map {requireNotNull(it.bake())},select,particleSelect).also {baked=it}
}
