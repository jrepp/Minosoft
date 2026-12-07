/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.entities.entities.animal.Pig
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.EntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityLayer
import de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.shader.SkeletalShader
import de.bixilon.minosoft.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import de.bixilon.minosoft.gui.rendering.system.base.shader.NativeShaderSource
import de.bixilon.minosoft.test.ITUtil.allocate
import org.lwjgl.opengl.GL11.*
import org.lwjgl.system.MemoryUtil.memAllocFloat
import java.awt.image.BufferedImage
import kotlin.time.Duration

/** Draw the pinned real-mod feature through the production tinted stream shader. */
internal object GeckoFireflyEntityStreamProbe {
    data class Counts(val opaque: Long, val total: Long, val fallbacks: Long)
    data class Result(val frames: Map<String, BufferedImage>, val counts: Map<String, Counts>)
    fun capture(context: RenderContext, model: BakedSkeletalModel, renderer: EntityRenderer<Pig>, buffer: FloatUniformBuffer,
                projection: Mat4f, textureUnits: Set<Int>, readFrame: () -> BufferedImage): Result {
        fun source(path: String): NativeShaderSource {
            val bytes = requireNotNull(javaClass.classLoader.getResourceAsStream("assets/minosoft/$path")).use { it.readBytes() }
            return NativeShaderSource(ResourceLocation("minosoft", path), bytes.decodeToString())
        }
        val system = context.system
        val native = system.shader.createGraphics(vertex = source("rendering/shader/skeletal/normal/normal.vsh"),
            tessellationControl = null, tessellationEvaluation = null, geometry = null,
            fragment = source("rendering/shader/skeletal/normal/normal.fsh"), patchVertices = null)
        val faceBuffer = system.createFloatUniformBuffer(memAllocFloat(SkeletalManager.MAX_GECKO_FACE_NORMALS * 4))
        val shader = SkeletalShader(native, buffer, faceBuffer)
        val previousManager = context.skeletal
        val manager = SkeletalManager::class.java.allocate()
        manager::buffer.forceSet(buffer); manager::geckoFaceNormals.forceSet(faceBuffer); manager::shader.forceSet(shader)
        var bufferLoaded = false; var shaderLoaded = false
        try {
            faceBuffer.init(); bufferLoaded = true
            // This isolated harness has only the uploaded static atlas; the
            // production Shader.load() texture-manager synchronization also
            // expects a dynamic atlas. Bind the same tested uniforms directly.
            native.load(); shaderLoaded = true
            context::skeletal.forceSet(manager)
            shader.use()
            native.setUniformBuffer("uSkeletalBuffer", buffer)
            native.setUniformBuffer("uGeckoFaceNormalBuffer", faceBuffer)
            native.setVec4f("uTintColor", Vec4f(1f))
            native.setUInt("uFogFlags", 0)
            shader.viewProjectionMatrix = projection
            val fallback = textureUnits.minOrNull() ?: error("No texture units")
            for (index in 0 until 16) if (native.hasUniform("uTextures[$index]")) native.setInt("uTextures[$index]", if (index in textureUnits) index else fallback)
            val frames = linkedMapOf<String, BufferedImage>()
            val counts = linkedMapOf<String, Counts>()
            for (lit in listOf(false, true)) {
                system.reset(faceCulling = false)
                glClearColor(.12f, .15f, .2f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                val subject = model.createInstance(context); subject.load()
                try {
                    val feature = SkeletalFeature(renderer, subject)
                    renderer.entity.data[17] = if (lit) 1 else 0
                    feature.update(Duration.ZERO)
                    subject.update(Vec3f.EMPTY); subject.transform.transform(subject.matrix.unsafe)
                    feature.drawLayer(EntityLayer.Opaque)
                    val opaque = subject.geckoLocalPositionDraws
                    feature.drawLayer(EntityLayer.Translucent)
                    require((if (lit) opaque >= 1 && subject.geckoLocalPositionDraws > opaque else opaque >= 2 && subject.geckoLocalPositionDraws == opaque)
                        && subject.geckoLocalPositionFallbacks == 0L) {
                        "Naturalist ${if (lit) "lit" else "unlit"} feature did not use the expected local-position passes"
                    }
                    require(!shader.geckoUseFaceNormals)
                    counts[if (lit) "lit" else "unlit"] = Counts(opaque, subject.geckoLocalPositionDraws, subject.geckoLocalPositionFallbacks)
                    frames[if (lit) "naturalist-entity-stream-lit.png" else "naturalist-entity-stream-unlit.png"] = readFrame()
                } finally { subject.unload() }
            }
            val unlit = frames.getValue("naturalist-entity-stream-unlit.png")
            val lit = frames.getValue("naturalist-entity-stream-lit.png")
            require((0 until lit.width * lit.height).any { lit.getRGB(it % lit.width, it / lit.width) != unlit.getRGB(it % lit.width, it / lit.width) }) {
                "Naturalist stream feature did not render a visible animated layer"
            }
            return Result(frames, counts)
        } finally {
            context::skeletal.forceSet(previousManager)
            if (shaderLoaded) shader.unload()
            if (bufferLoaded) faceBuffer.unload()
            system.reset()
        }
    }
}
