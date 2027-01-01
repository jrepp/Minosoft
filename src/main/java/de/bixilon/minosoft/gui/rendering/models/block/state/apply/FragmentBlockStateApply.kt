/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.state.render.FragmentBlockRender
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager

class FragmentBlockStateApply(private val base: BlockStateApply, parts: Map<ModelFragments.Cell,BlockStateApply>) : BlockStateApply {
    private val parts=parts.toMap()
    init { require(parts.size in 1..512) }
    override fun load(textures: TextureManager) { base.load(textures);parts.values.forEach { it.load(textures) } }
    override fun bake() = base.bake()?.let { full -> FragmentBlockRender(full,parts.mapValues { requireNotNull(it.value.bake()) }) }
}
