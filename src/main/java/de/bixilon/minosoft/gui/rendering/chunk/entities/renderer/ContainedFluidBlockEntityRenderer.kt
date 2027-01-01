/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk.entities.renderer

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.feature.block.BlockMeshBuilder
import de.bixilon.minosoft.gui.rendering.system.base.BlendingFunctions
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates

/** Retains at most two contained-fluid layers; replacement is prepared before old GPU state retires. */
class ContainedFluidBlockEntityRenderer(
    override val entity: BlockEntity,
    private val context: RenderContext,
    private val sample: () -> List<ContainedFluidVolume>,
) : BlockEntityRenderer {
    private var accepted: List<ContainedFluidVolume> = emptyList()
    private var meshes: List<Mesh> = emptyList()
    private var light = LightLevel.MAX
    private var closed = false
    override val hasTranslucentPass = true
    override fun draw() = Unit
    override fun update(light: LightLevel) { this.light = light }
    override fun load() { check(!closed); prepareMeshes() }

    private fun prepareMeshes() {
        check(!closed)
        val next = sample()
        require(next.size <= 2)
        if (next == accepted) return
        val candidate = ArrayList<Mesh>(next.size)
        try {
            for (volume in next) {
                val texture = requireNotNull(context.textures.static[volume.texture]) { "Contained fluid texture was not prepared" }
                val builder = BlockMeshBuilder(context)
                try { volume.render(builder, texture); candidate += builder.bake() }
                catch (failure: Throwable) {
                    try { builder.drop() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                    throw failure
                }
            }
            candidate.forEach { it.load() }
        } catch (failure: Throwable) {
            for (mesh in candidate) try { retire(mesh) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
        val previous = meshes
        meshes = candidate
        accepted = next.toList()
        retireAll(previous)
    }

    override fun drawTranslucent() {
        if (closed) return
        prepareMeshes()
        if (meshes.isEmpty()) return
        val shader = requireNotNull(context.renderer[EntitiesRenderer]).features.block.shader
        val offset = context.camera.offset.offset
        val matrix = MMat4f().apply {
            translateAssign((entity.position.x-offset.x).toFloat(), (entity.position.y-offset.y).toFloat(), (entity.position.z-offset.z).toFloat())
        }.unsafe
        try {
            context.system.reset(blending = true, faceCulling = true, depthMask = true,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
            shader.use()
            shader.matrix = matrix
            for (index in meshes.indices) {
                shader.tint = context.light.map.buffer[light.with(block = maxOf(light.block, accepted[index].emission)).index]
                meshes[index].draw()
            }
        } finally { context.system.reset() }
    }

    override fun unload() = clear()
    override fun drop() = clear()
    private fun clear() {
        if (closed) return
        closed = true
        val previous = meshes
        meshes = emptyList(); accepted = emptyList()
        retireAll(previous)
    }
    private fun retireAll(values: List<Mesh>) {
        var failure: Throwable? = null
        for (mesh in values) try { retire(mesh) } catch (error: Throwable) {
            failure?.addSuppressed(error) ?: run { failure = error }
        }
        failure?.let { throw it }
    }
    private fun retire(mesh: Mesh) {
        when (mesh.state) {
            MeshStates.PREPARING -> mesh.drop()
            MeshStates.LOADED -> mesh.unload()
            else -> Unit
        }
    }
}
