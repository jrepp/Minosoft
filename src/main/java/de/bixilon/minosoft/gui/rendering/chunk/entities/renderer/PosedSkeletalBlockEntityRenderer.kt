/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk.entities.renderer

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRendererInspectable
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRendererInspection
import de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance

/** Owns one retained native skeletal model; producers supply local procedural poses only. */
class PosedSkeletalBlockEntityRenderer(
    override val entity: BlockEntity,
    private val context: RenderContext,
    private val model: BakedSkeletalModel,
    private val source: String,
    override val extendedBounds: de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderBounds? = null,
    alphaCutoff: Float = .1f,
    private val pose: (TransformInstance) -> Unit,
) : BlockEntityRendererInspectable {
    private val skeletal = try {
        require(model.transformCount in 1..SkeletalManager.MAX_TRANSFORMS)
        require(source.length in 1..256)
        require(alphaCutoff.isFinite() && alphaCutoff in 0f..1f)
        model.createInstance(context).also { it.alphaCutoff = alphaCutoff }
    } catch (failure: Throwable) {
        try { model.retire() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
        throw failure
    }
    private var light = LightLevel.MAX
    private var closed = false
    private var draws = 0L

    override fun update(light: LightLevel) { this.light = light }

    override fun draw() {
        if (closed || skeletal.state != SkeletalModelStates.LOADED) return
        skeletal.transform.reset()
        pose(skeletal.transform)
        val offset = context.camera.offset.offset
        skeletal.matrix.apply {
            clearAssign()
            translateAssign((entity.position.x-offset.x).toFloat(), (entity.position.y-offset.y).toFloat(), (entity.position.z-offset.z).toFloat())
        }
        skeletal.transform.transform(skeletal.matrix.unsafe)
        try {
            skeletal.draw(light)
            draws++
        } finally { context.system.reset() }
    }

    override fun inspect() = BlockEntityRendererInspection(source, draws, 0L, 0L, emptyList(), 0, skeletal.transform)

    override fun load() {
        check(!closed) { "Renderer is closed" }
        if (skeletal.state != SkeletalModelStates.PREPARING) return
        try {
            model.load()
            skeletal.load()
        } catch (failure: Throwable) {
            try { clear() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    override fun unload() = clear()
    override fun drop() = clear()
    private fun clear() {
        if (closed) return
        closed = true
        var failure: Throwable? = null
        try {
            when (skeletal.state) {
                SkeletalModelStates.PREPARING -> skeletal.drop()
                SkeletalModelStates.LOADED -> skeletal.unload()
                else -> Unit
            }
        } catch (error: Throwable) { failure = error }
        try { model.retire() } catch (error: Throwable) { failure?.addSuppressed(error) ?: run { failure = error } }
        failure?.let { throw it }
    }
}
