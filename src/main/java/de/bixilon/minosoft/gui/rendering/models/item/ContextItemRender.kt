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
import java.util.Collections

/** Native context selection happens before mesh caching and display transform application. */
class ContextItemRender(private val base: ItemRender,views: Map<DisplayPositions,ItemRender>): ItemRender {
    private val views=Collections.unmodifiableMap(LinkedHashMap(views))
    init { require(views.size<=DisplayPositions.VALUES.size) }
    override val particle get()=base.particle
    fun select(position: DisplayPositions): ItemRender=views[position] ?: base
    override fun render(gui: GUIRenderer,offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?,size: Vec2f,stack: ItemStack,tints: RGBArray?) =
        select(DisplayPositions.GUI).resolve(stack,display=DisplayPositions.GUI).render(gui,offset,consumer,options,size,stack,tints)
    override fun render(offset: Vec3f,consumer: BlockVertexConsumer,stack: ItemStack,tints: RGBArray?) =
        base.resolve(stack).render(offset,consumer,stack,tints)
    override fun getDisplay(position: DisplayPositions,stack: ItemStack?) =
        (if(stack==null) select(position) else select(position).resolve(stack,display=position)).getDisplay(position,stack)
    override fun isFlat(stack: ItemStack)=base.resolve(stack).isFlat(stack)
    override fun isSprite(stack: ItemStack)=base.resolve(stack).isSprite(stack)
}
