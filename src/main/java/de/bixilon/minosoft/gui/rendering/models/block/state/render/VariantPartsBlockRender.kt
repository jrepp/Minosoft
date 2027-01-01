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
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelTintState
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay

/** State-selected assemblies preserve normal face culling, AO, light and material emission. */
class VariantPartsBlockRender(
    private val base: BlockRender,
    variants: List<List<BlockRender>>,
    private val select: (BlockEntity?) -> IntArray,
) : BlockRender by base {
    private val variants = variants.map { it.toList() }
    init {
        require(this.variants.size in 1..64 && this.variants.all { it.size in 1..16 })
    }

    private inline fun parts(entity: BlockEntity?, emit: (BlockRender) -> Unit) {
        val selected = select(entity)
        require(selected.size == variants.size)
        for (index in selected.indices) require(selected[index] in variants[index].indices)
        emit(base)
        for (index in selected.indices) emit(variants[index][selected[index]])
    }

    // Parts can change with entity data, so never advertise a fixed occluding side.
    override fun getProperties(direction: Directions) = null
    override fun matches(state: BlockState, other: BlockState?) = false

    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
        var rendered = false
        val materialTints=(entity as? ModelTintState)?.modelTints() ?: tints
        parts(entity) { rendered = it.render(props, position, state, entity, materialTints) || rendered }
        return rendered
    }

    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) {
        parts(null) { it.render(consumer, state, tints, offset, light) }
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        parts(null) { it.render(offset, consumer, stack, tints) }
    }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        val projected = BlockGUIConsumer(gui, offset, consumer, options, getDisplay(DisplayPositions.GUI, stack) ?: ModelDisplay.DEFAULT, size)
        render(Vec3f.EMPTY, projected, stack, tints)
        projected.flush()
    }
}
