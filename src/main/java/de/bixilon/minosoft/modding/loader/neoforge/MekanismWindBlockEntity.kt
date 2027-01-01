/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.RenderingStates
import de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.PosedSkeletalBlockEntityRenderer
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.RenderAnimationClock

/** Source client-only rotor angle: active state is replicated, with no local power simulation. */
class MekanismWindBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState,
    private val clock: () -> Double = RenderAnimationClock::ticks) : BlockEntity(session,position,state) {
    private data class Visual(val active: Boolean, val facing: String)
    @Volatile private var visual = read(state)
    private val animation = MekanismWorldWindClock()
    val angle get() = animation.angle
    private fun read(state: BlockState) = Visual(state.properties.entries.any { it.key.name=="active" && it.value.toString()=="true" },
        state.properties.entries.firstOrNull { it.key.name=="facing" }?.value?.toString() ?: "north")

    override fun update(state: BlockState) {
        val now = clock()
        animation.sample(now,visual.active,speed(),false)
        super.update(state); visual = read(state)
        animation.sample(now,visual.active,speed(),false)
    }
    fun speed(): Float = 32f*(position.y.toLong()+4-session.world.dimension.minY)/session.world.dimension.height
    fun sample(ticks: Double, paused: Boolean) = animation.sample(ticks,visual.active,speed(),paused)

    override fun createRenderer(context: RenderContext) = PosedSkeletalBlockEntityRenderer(this, context,
        MekanismWindWorldModels.bake(context), MekanismWindWorldModels.id.toString(), extendedBounds = MekanismWindWorldModels.bounds) { root ->
        val state = visual
        root.matrix.set(MekanismWindWorldModels.facing(state.facing))
        root.children.getValue("rotor").matrix.set(MekanismWindWorldModels.rotor(
            sample(clock(),context.state==RenderingStates.PAUSED)))
    }
}
