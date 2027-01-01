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
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions

/** Prepared alternatives selected by a source-owned bounded callback; renderer knows no source stack encoding. */
class SelectedItemRender(variants: List<ItemRender>,private val select: (ItemStack)->Int) : ItemRender by base(variants) {
    private val variants=java.util.List.copyOf(variants)
    private companion object {fun base(variants: List<ItemRender>): ItemRender {require(variants.size in 1..256);return variants.first()}}
    private fun selected(stack: ItemStack)=variants[select(stack).also {require(it in variants.indices)}]
    override fun getDisplay(position: DisplayPositions,stack: ItemStack?) = (if(stack==null)variants.first() else selected(stack)).getDisplay(position,stack)
    override fun isFlat(stack: ItemStack)=selected(stack).isFlat(stack)
    override fun isSprite(stack: ItemStack)=selected(stack).isSprite(stack)
    override fun render(gui: GUIRenderer,offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?,size: Vec2f,stack: ItemStack,tints: RGBArray?) =
        selected(stack).render(gui,offset,consumer,options,size,stack,tints)
    override fun render(offset: Vec3f,consumer: BlockVertexConsumer,stack: ItemStack,tints: RGBArray?) = selected(stack).render(offset,consumer,stack,tints)
}
