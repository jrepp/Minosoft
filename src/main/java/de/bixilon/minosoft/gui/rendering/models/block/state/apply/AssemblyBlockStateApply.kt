/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.minosoft.gui.rendering.models.block.state.render.AssemblyBlockRender
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager

class AssemblyBlockStateApply(private val base: BlockStateApply, children: Map<String,BlockStateApply>, itemOrder: List<String>) : BlockStateApply {
    private val children=children.toMap()
    private val itemOrder=itemOrder.toList()
    override fun load(textures: TextureManager) { base.load(textures);children.values.forEach { it.load(textures) } }
    override fun bake() = base.bake()?.let { full -> AssemblyBlockRender(full,children.mapValues { requireNotNull(it.value.bake()) },itemOrder) }
}
