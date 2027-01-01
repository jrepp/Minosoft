/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockGUIConsumer
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay

/** Fixed geometry plus independently selected source-neutral part variants, sharing one GUI projection. */
class VariantPartsItemRender(
    private val base: ItemRender,
    variants: List<List<ItemRender>>,
    private val select: (ItemStack) -> IntArray,
) : ItemRender by base {
    private val variants = variants.map { it.toList() }

    init {
        require(this.variants.size in 1..64)
        require(this.variants.all { it.size in 1..16 })
    }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        val projected = BlockGUIConsumer(gui, offset, consumer, options, getDisplay(DisplayPositions.GUI, stack) ?: ModelDisplay.DEFAULT, size)
        render(Vec3f.EMPTY, projected, stack, tints)
        projected.flush()
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        val selected = select(stack)
        require(selected.size == variants.size)
        for (index in selected.indices) require(selected[index] in variants[index].indices)
        base.render(offset, consumer, stack, tints)
        for (index in selected.indices) variants[index][selected[index]].render(offset, consumer, stack, tints)
    }
}
