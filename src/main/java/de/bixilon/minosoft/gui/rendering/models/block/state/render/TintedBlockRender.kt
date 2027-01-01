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
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Immutable indexed material colors shared by terrain and direct block rendering. */
class TintedBlockRender(private val base: BlockRender, tints: RGBArray) : BlockRender by base {
    private val colors = RGBArray(tints.array.copyOf())
    init { require(colors.size in 1..256 && colors.array.all { it in 0..0xffffff }) }

    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
        val fixed = if (props.tintCache == null) props else WorldRenderProps(props.offset, props.mesh, props.random,
            props.neighbours, props.light, props.details, props.ao, props.smoothLight, tintCache = null)
        return base.render(fixed, position, state, entity, colors)
    }
    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) =
        base.render(consumer, state, colors, offset, light)
    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) =
        base.render(offset, consumer, stack, colors)
    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) =
        base.render(gui, offset, consumer, options, size, stack, colors)
    override fun matches(state: BlockState, other: BlockState?): Boolean = this === other?.model
}
