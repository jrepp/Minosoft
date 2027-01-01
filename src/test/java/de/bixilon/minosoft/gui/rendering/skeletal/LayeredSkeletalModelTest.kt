/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal


import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedEntityTextureLayer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.VertexBuffer
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

class LayeredSkeletalModelTest {
    @Test
    fun `only layer-owned geometry skips base upload and unload`() {
        for (onlyLayers in listOf(true, false)) {
            val calls = mutableListOf<String>()
            val type = VertexBuffer::class.java
            fun mesh(name: String) = Mesh(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                calls.add("$name.${method.name}")
                null
            } as VertexBuffer)
            val texture = ResourceLocation("test", "skin")
            val layer = BakedEntityTextureLayer(setOf(texture), mapOf(texture to mesh("skin")))
            val model = BakedSkeletalModel(mesh("base"), BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap(),
                entityTextureLayers = mapOf(texture to layer), layeredOnly = onlyLayers)
            model.load()
            model.unload()
            assertEquals(listOf("skin.init", "skin.unload"), calls.filter { it.startsWith("skin.") })
            val expected = if (onlyLayers) listOf("base.drop") else listOf("base.init", "base.unload")
            assertEquals(expected, calls.filter { it.startsWith("base.") })
        }
    }
}
