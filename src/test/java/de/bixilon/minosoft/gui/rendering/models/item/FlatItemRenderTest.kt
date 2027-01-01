/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.system.base.texture.loader.TextureLoader
import de.bixilon.minosoft.gui.rendering.system.base.texture.loader.TextureLoaderResult
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.system.opengl.texture.OpenGlTextureData
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class FlatItemRenderTest {
    @Test
    fun `each generated item layer samples only its physical diffuse region`() {
        val layers = arrayOf(texture(Vec2f(1f, 1f / 3f)), texture(Vec2f(0.5f, 1f / 6f)), texture(null))
        val stack = ItemStack(object : Item(ResourceLocation.of("minecraft:iron_ingot")) {})
        val captured = mutableListOf<PackedUVArray>()
        val consumer = object : BlockVertexConsumer {
            override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
                assertSame(layers[captured.size], texture)
                captured += uv
            }
        }
        FlatItemRender(layers, null).render(Vec3f.EMPTY, consumer, stack, null)
        assertEquals(3, captured.size)
        for ((index, end) in listOf(Vec2f(1f, 1f / 3f), Vec2f(0.5f, 1f / 6f), Vec2f(1f)).withIndex()) {
            val corners = (0..3).map { captured[index][it] }
            assertEquals(0f, corners.minOf { it.u }, 0.0003f)
            assertEquals(0f, corners.minOf { it.v }, 0.0003f)
            assertEquals(end.x, corners.maxOf { it.u }, 0.0003f)
            assertEquals(end.y, corners.maxOf { it.v }, 0.0003f)
        }
    }

    private fun texture(end: Vec2f?) = Texture(object : TextureLoader {
        override fun load(context: RenderContext): TextureLoaderResult = error("CPU geometry must not load textures")
    }).apply { renderData = OpenGlTextureData(0, 1, end) }
}
