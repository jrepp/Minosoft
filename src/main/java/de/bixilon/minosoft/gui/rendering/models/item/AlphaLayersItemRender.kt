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
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockGUIConsumer
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Fixed material layers projected together, with ordinary source-alpha blending. */
class AlphaLayersItemRender(private val base: ItemRender, layers: List<Layer>) : ItemRender by base {
    data class Layer(val model: ItemRender, val opacity: Float) {
        init { require(opacity.isFinite() && opacity in 0f..1f) }
    }
    private val layers = layers.toList()
    init { require(this.layers.size in 1..32) }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        val projected = BlockGUIConsumer(gui, offset, consumer, options, getDisplay(DisplayPositions.GUI, stack) ?: ModelDisplay.DEFAULT, size)
        render(Vec3f.EMPTY, projected, stack, tints)
        projected.flush()
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        base.render(offset,consumer,stack,tints)
        for (layer in layers) {
            if (layer.opacity == 0f) continue
            layer.model.render(offset,OpacityConsumer(consumer,layer.opacity),stack,tints)
        }
    }

    private class OpacityConsumer(private val target: BlockVertexConsumer, private val opacity: Float) : BlockVertexConsumer {
        override fun ensureSize(primitives: Int) = target.ensureSize(primitives)
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) =
            addQuad(offset,positions,uv,texture,light,tint.rgba(),ao)
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray) =
            target.addQuad(offset,positions,uv,texture,light,tint.with(alpha = (tint.alpha*opacity).toInt()),ao)
    }
}
