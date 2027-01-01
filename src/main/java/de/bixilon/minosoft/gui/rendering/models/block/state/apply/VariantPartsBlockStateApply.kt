/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.gui.rendering.models.block.state.render.VariantPartsBlockRender
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager

/** Prepare every bounded alternative before baking the shared world renderer. */
class VariantPartsBlockStateApply(
    private val base: BlockStateApply,
    variants: List<List<BlockStateApply>>,
    private val select: (BlockEntity?) -> IntArray,
) : BlockStateApply {
    private val variants = variants.map { it.toList() }
    init {
        require(this.variants.size in 1..64 && this.variants.all { it.size in 1..16 })
    }

    override fun load(textures: TextureManager) {
        base.load(textures)
        for (group in variants) for (part in group) part.load(textures)
    }

    override fun bake() = base.bake()?.let { base ->
        VariantPartsBlockRender(base, variants.map { group -> group.map { requireNotNull(it.bake()) } }, select)
    }
}
