/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.render

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay

/** World order and item passes remain distinct; root display is applied once to the complete assembly. */
class AssemblyBlockRender(private val base: BlockRender, children: Map<String,BlockRender>, itemOrder: List<String>) : BlockRender by base {
    private val children=children.values.toList()
    private val passes=itemOrder.map { requireNotNull(children[it]) }
    override fun getProperties(direction: Directions)=null
    override fun matches(state: BlockState,other: BlockState?)=false
    override fun render(props: WorldRenderProps,position: BlockPosition,state: BlockState,entity: BlockEntity?,tints: RGBArray?): Boolean {
        var rendered=false
        for(child in children) rendered=child.render(props,position,state,entity,tints) || rendered
        return rendered
    }
    override fun render(consumer: BlockVertexConsumer,state: BlockState,tints: RGBArray?,offset: Vec3f?,light: ByteArray?) {
        for(child in children) child.render(consumer,state,tints,offset,light)
    }
    override fun render(offset: Vec3f,consumer: BlockVertexConsumer,stack: ItemStack,tints: RGBArray?) {
        for(child in passes) child.render(offset,consumer,stack,tints)
    }
    override fun render(gui: GUIRenderer,offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?,size: Vec2f,stack: ItemStack,tints: RGBArray?) {
        val projected=BlockGUIConsumer(gui,offset,consumer,options,getDisplay(DisplayPositions.GUI,stack) ?: ModelDisplay.DEFAULT,size)
        render(Vec3f.EMPTY,projected,stack,tints);projected.flush()
    }
}
