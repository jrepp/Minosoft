/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state.render

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelTintState
import java.util.Random

/** Native state selection; explicit entity palettes remain independent from spatial biome tint caches. */
class SelectedBlockRender(variants: List<BlockRender>,private val select: (BlockEntity?)->Int,
    private val particleSelect: (BlockPosition)->Int = {0}) : BlockRender by base(variants) {
    private val variants=java.util.List.copyOf(variants)
    private companion object {fun base(variants: List<BlockRender>): BlockRender {require(variants.size in 1..16);return variants.first()}}
    private fun choice(index: Int)=variants[index.also {require(it in variants.indices)}]
    override fun getDisplay(position: DisplayPositions,stack: ItemStack?)=choice(select(null)).getDisplay(position,stack)
    override fun isFlat(stack: ItemStack)=choice(select(null)).isFlat(stack)
    override fun isSprite(stack: ItemStack)=choice(select(null)).isSprite(stack)
    override fun render(gui: GUIRenderer,offset: Vec2f,consumer: GuiVertexConsumer,options: GUIVertexOptions?,size: Vec2f,stack: ItemStack,tints: RGBArray?)=choice(select(null)).render(gui,offset,consumer,options,size,stack,tints)
    override fun getProperties(direction: Directions)=null
    override fun matches(state: BlockState,other: BlockState?)=false
    override fun getParticleTexture(random: Random?,position: BlockPosition)=choice(particleSelect(position)).getParticleTexture(random,position)
    override fun render(props: WorldRenderProps,position: BlockPosition,state: BlockState,entity: BlockEntity?,tints: RGBArray?): Boolean {
        val colors=(entity as? ModelTintState)?.modelTints()
        val selected=choice(select(entity))
        val fixed=if(colors==null || props.tintCache==null)props else WorldRenderProps(props.offset,props.mesh,props.random,props.neighbours,props.light,props.details,props.ao,props.smoothLight,tintCache=null)
        return selected.render(fixed,position,state,entity,colors ?: tints)
    }
    override fun render(consumer: BlockVertexConsumer,state: BlockState,tints: RGBArray?,offset: Vec3f?,light: ByteArray?)=choice(select(null)).render(consumer,state,tints,offset,light)
    override fun render(offset: Vec3f,consumer: BlockVertexConsumer,stack: ItemStack,tints: RGBArray?)=choice(select(null)).render(offset,consumer,stack,tints)
}
