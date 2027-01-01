/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk.entities.renderer

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates

/** Retained source-neutral translucent geometry; source adapters supply only local poses. */
class AnimatedTexturedBlockEntityRenderer(
    override val entity: BlockEntity,
    private val context: RenderContext,
    private val mesh: Mesh,
    private val opacity: () -> Float,
    private val pose: () -> Mat4f,
) : BlockEntityRenderer {
    override val hasTranslucentPass = true
    override fun draw() = Unit

    override fun drawTranslucent() {
        if (mesh.state != MeshStates.LOADED) return
        val alpha = opacity()
        require(alpha.isFinite() && alpha in 0f..1f)
        if (alpha == 0f) return
        val local = pose()
        require(local._0.array.all(Float::isFinite))
        val offset = context.camera.offset.offset
        val matrix = MMat4f().apply {
            translateAssign((entity.position.x - offset.x).toFloat(), (entity.position.y - offset.y).toFloat(), (entity.position.z - offset.z).toFloat())
        }.unsafe * local
        try {
            context.system.reset(blending = true, faceCulling = true, depthMask = true,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
            val shader = context.shaders.texturedModelShader
            shader.use()
            shader.matrix = matrix
            shader.opacity = alpha
            mesh.draw()
        } finally { context.system.reset() }
    }

    override fun load() { if (mesh.state == MeshStates.PREPARING) mesh.load() }
    override fun unload() = clear()
    override fun drop() = clear()
    private fun clear() {
        when (mesh.state) {
            MeshStates.PREPARING -> mesh.drop()
            MeshStates.LOADED -> mesh.unload()
            else -> Unit
        }
    }
}
