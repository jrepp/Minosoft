/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.mat.mat4.f.MMat4f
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
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockGUIConsumer
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.PremultipliedTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Bounded rigid parts: geometry is fixed; only their local matrices change. */
class AnimatedPartsItemRender(
    val base: ItemRender,
    parts: List<ItemRender>,
    private val poses: (ItemStack) -> List<Mat4f>,
    private val revision: () -> Long,
    val bounds: Pair<Vec3f,Vec3f>? = null,
    blends: List<ItemPartBlend> = List(parts.size) { ItemPartBlend.STRAIGHT },
    private val animated: (ItemStack) -> Boolean = { true },
) : ItemRender by base {
    val parts = parts.toList()
    val blends = blends.toList()
    init { require(this.parts.size in 1..32 && this.blends.size == this.parts.size) }
    fun animationRevision() = revision()
    fun animates(stack: ItemStack): Boolean = animated(stack)
    fun snapshot(stack: ItemStack): List<Mat4f> {
        val snapshot = poses(stack)
        require(snapshot.size==parts.size)
        return snapshot.map { pose ->
            MMat4f().apply { set(pose) }.unsafe.also { require(it._0.array.all(Float::isFinite)) { "Nonfinite item part pose" } }
        }
    }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        val projected = BlockGUIConsumer(gui,offset,consumer,options,getDisplay(DisplayPositions.GUI,stack) ?: ModelDisplay.DEFAULT,size)
        bounds?.let { projected.fixedBounds(it.first,it.second) }
        render(Vec3f.EMPTY,projected,stack,tints)
        projected.flush()
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        val snapshot = snapshot(stack)
        base.render(offset,consumer,stack,tints)
        for (index in parts.indices) parts[index].render(offset,PosedConsumer(consumer,snapshot[index],blends[index]),stack,tints)
    }

    private class PosedConsumer(private val target: BlockVertexConsumer, private val pose: Mat4f, private val blend: ItemPartBlend) : BlockVertexConsumer {
        private val textures = java.util.IdentityHashMap<ShaderTexture, ShaderTexture>()
        private val scratch = FloatArray(12)
        override fun ensureSize(primitives: Int) = target.ensureSize(primitives)
        override fun addQuad(offset: Vec3f, positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) =
            addQuad(offset,positions,uv,texture,light,tint.rgba(),ao)
        override fun addQuad(offset: Vec3f, positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray) {
            for (vertex in 0..3) {
                val i=vertex*3
                val point=pose*Vec3f(positions[i],positions[i+1],positions[i+2])
                scratch[i]=point.x; scratch[i+1]=point.y; scratch[i+2]=point.z
            }
            val material = if (blend == ItemPartBlend.PREMULTIPLIED) textures.getOrPut(texture) { PremultipliedTexture(texture) } else texture
            target.addQuad(offset,scratch,uv,material,light,tint,ao)
        }
    }
}
