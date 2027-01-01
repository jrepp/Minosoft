/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.MutableJsonObject
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockEntityShapeProvider
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockShapeSnapshot
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariantState
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelTintState
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Only replicated source presentation/shape state; the original authority owns transfers and routing. */
class MekanismTransmitterBlockEntity(session: PlaySession,position: BlockPosition,state: BlockState,
    private val large: Boolean,private val glass: Boolean,private val diversion: Boolean=false):
    BlockEntity(session,position,state),BlockEntityShapeProvider,ModelPartVariantState,ModelTintState {
    private data class Snapshot(val connections: MekanismCableConnections,val color: Int?,val shapes: BlockShapeSnapshot)
    @Volatile private var snapshot: Snapshot=Snapshot(MekanismCableConnections(),null,shape(IntArray(6) { 3 }))
    private fun shape(modes: IntArray)=if(large) MekanismTransmitterShapes.snapshot(modes) else MekanismCableShapes.snapshot(modes)
    override val blockShapes get()=snapshot.shapes
    override fun modelPartSelection(): IntArray {
        val value=snapshot
        val solid=if(diversion) value.connections.modes() else value.connections.visuals()
        return if(!glass) solid else solid+IntArray(6) { if(value.color==null) 0 else solid[it]+1 }
    }
    override fun modelTints()=RGBArray(intArrayOf(0xffffff,snapshot.color?.let { COLORS[it] } ?: 0xffffff))
    @Synchronized override fun updateNBT(nbt: JsonObject) {
        val previous=snapshot
        val connections=previous.connections.update(nbt)
        val color=if(!glass || nbt["color"]==null) null else {
            val raw=nbt["color"];require(raw is Byte || raw is Short || raw is Int)
            (raw as Number).toInt().let { if(it<0) null else Math.floorMod(it,COLORS.size) }
        }
        val modes=connections.modes()
        val shapes=if(modes.contentEquals(previous.connections.modes())) previous.shapes else shape(modes)
        snapshot=Snapshot(connections,color,shapes)
    }
    override fun toNbt(nbt: MutableJsonObject) {
        val value=snapshot;nbt.putAll(value.connections.write());if(glass) nbt["color"]=value.color ?: -1
    }
    companion object {
        // Original pinned EnumColor order, including the two dye-completeness entries.
        private val COLORS=intArrayOf(0x404040,0x366bd0,0x59c15f,0x00f3d0,0xc9071f,0xa460d9,0xffa160,0xcfcfcf,
            0x7a7a7a,0x559eff,0x75ff89,0x30fff9,0xff383c,0xd55ecb,0xffdd4f,0xffffff,0xa17649,0xffbcc4)
    }
}
