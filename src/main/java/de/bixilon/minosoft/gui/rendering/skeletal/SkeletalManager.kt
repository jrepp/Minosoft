/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.shader.LightmapSkeletalShader
import de.bixilon.minosoft.gui.rendering.skeletal.shader.SkeletalShader
import org.lwjgl.system.MemoryUtil.memAllocFloat

class SkeletalManager(
    val context: RenderContext,
) {
    val buffer = context.system.createStreamingUniformBuffer(memAllocFloat(MAX_TRANSFORMS * Mat4f.LENGTH))
    val geckoFaceNormals = context.system.createFloatUniformBuffer(memAllocFloat(MAX_GECKO_FACE_NORMALS * 4))
    val shader = context.system.shader.create(minosoft("skeletal/normal")) { SkeletalShader(it, buffer, geckoFaceNormals) }
    val lightmapShader = context.system.shader.create(minosoft("skeletal/lightmap")) { LightmapSkeletalShader(it, buffer, geckoFaceNormals) }

    fun init() {
        buffer.init()
        try {
            geckoFaceNormals.init()
        } catch (error: Throwable) {
            try { buffer.unload() } catch (cleanup: Throwable) { error.addSuppressed(cleanup) }
            throw error
        }
    }

    fun postInit() {
        shader.load()
        lightmapShader.load()
    }

    fun upload(instance: SkeletalInstance) {
        instance.transform.pack(buffer.data)
        buffer.upload(0, uploadEndIndex(instance.model.transformCount))
    }

    fun unload() {
        geckoFaceNormals.unload()
        buffer.unload()
    }

    companion object {
        const val MAX_TRANSFORMS = 64
        const val MAX_GECKO_FACE_NORMALS = 1024

        internal fun uploadEndIndex(transformCount: Int): Int {
            require(transformCount > 0) { "A skeletal model must contain at least one transform." }
            return Math.multiplyExact(transformCount, Mat4f.LENGTH) - 1
        }
    }
}
