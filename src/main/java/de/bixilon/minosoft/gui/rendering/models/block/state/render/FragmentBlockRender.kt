/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.render

import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragmentState

/** All geometry is baked up front. Rendering only selects an immutable native fragment. */
class FragmentBlockRender(private val base: BlockRender, parts: Map<ModelFragments.Cell,BlockRender>) : BlockRender by base {
    private val parts=parts.toMap()
    override fun getProperties(direction: Directions) = null
    override fun matches(state: BlockState, other: BlockState?) = false
    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
        val cell=(entity as? ModelFragmentState)?.modelFragmentCell() ?: return base.render(props,position,state,entity,tints)
        return parts[cell]?.render(props,position,state,entity,tints) ?: false
    }
}
