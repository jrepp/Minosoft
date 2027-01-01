/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockEntityShapeProvider
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockShapeSnapshot
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.MutableJsonObject
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Replicated visual connections only; the remote source server owns network energy and transfer. */
class MekanismCableBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session,position,state), BlockEntityShapeProvider, de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariantState {
    private data class Snapshot(val connections: MekanismCableConnections, val shapes: BlockShapeSnapshot)
    @Volatile private var snapshot = Snapshot(MekanismCableConnections(),MekanismCableShapes.fallback)
    override val blockShapes get() = snapshot.shapes
    fun modes() = snapshot.connections.modes()
    fun visuals() = snapshot.connections.visuals()
    override fun modelPartSelection() = visuals()
    @Synchronized override fun updateNBT(nbt: JsonObject) {
        val previous=snapshot
        val connections=previous.connections.update(nbt)
        val modes=connections.modes()
        val shapes=if (modes.contentEquals(previous.connections.modes())) previous.shapes else MekanismCableShapes.snapshot(modes)
        snapshot=Snapshot(connections,shapes)
    }
    override fun toNbt(nbt: MutableJsonObject) { nbt.putAll(snapshot.connections.write()) }
}
