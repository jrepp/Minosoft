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
import de.bixilon.minosoft.data.Axes
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.light.ao.AmbientOcclusionUtil
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockGUIConsumer
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.models.util.CuboidUtil
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray

data class ItemCuboidLayer(val from: Vec3f, val to: Vec3f, val texture: Texture, val tint: RGBColor) {
    init {
        for (axis in Axes.VALUES) require(from[axis].isFinite() && to[axis].isFinite() && from[axis] >= 0f && to[axis] <= 1f && from[axis] < to[axis])
    }
}

/** Source-neutral contained liquid geometry, projected together with its shell in GUI views. */
class ContainedCuboidItemRender(private val shell: ItemRender, private val sample: (ItemStack) -> ItemCuboidLayer?) : ItemRender by shell {
    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        val projected = BlockGUIConsumer(gui, offset, consumer, options, getDisplay(DisplayPositions.GUI, stack) ?: ModelDisplay.DEFAULT, size)
        render(Vec3f.EMPTY, projected, stack, tints)
        projected.flush()
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        sample(stack)?.let { layer ->
            for (side in Directions.VALUES) {
                if (side == Directions.DOWN) continue
                val positions = CuboidUtil.positions(side, layer.from, layer.to)
                val uv = FloatArray(8)
                for (vertex in 0..3) {
                    val x = positions[vertex * 3]
                    val y = positions[vertex * 3 + 1]
                    val z = positions[vertex * 3 + 2]
                    val u = when (side) {
                        Directions.NORTH, Directions.UP -> x
                        Directions.SOUTH -> layer.from.x + layer.to.x - x
                        Directions.EAST -> z
                        Directions.WEST -> layer.from.z + layer.to.z - z
                    }
                    val v = if (side == Directions.UP) 1f - z else 1f - y
                    val transformed = layer.texture.transformUV(Vec2f(u, v))
                    uv[vertex * 2] = transformed.x
                    uv[vertex * 2 + 1] = transformed.y
                }
                consumer.addQuad(offset, positions, UnpackedUVArray(uv).pack(), layer.texture, 0xff, layer.tint, AmbientOcclusionUtil.EMPTY)
            }
        }
        shell.render(offset, consumer, stack, tints)
    }
}
