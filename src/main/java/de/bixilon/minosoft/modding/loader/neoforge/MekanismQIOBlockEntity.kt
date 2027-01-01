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
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariantState
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelTintState
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Only replicated source visual state. The reference authority owns frequencies, item counts and redstone output. */
class MekanismQIOBlockEntity(session: PlaySession,position: BlockPosition,state: BlockState,private val palette: ()->List<Int>) :
    BlockEntity(session,position,state),ModelPartVariantState,ModelTintState {
    data class Visuals(val emitting: Boolean=false,val color: Int?=null)
    @Volatile private var value=Visuals()
    fun visuals()=value
    override fun modelPartSelection()=intArrayOf(if(value.emitting)1 else 0)
    override fun modelTints(): RGBArray {
        val colors=palette();require(colors.size==18)
        return RGBArray(intArrayOf(0xffffff,value.color?.let {colors[it]} ?: 0xffffff))
    }
    @Synchronized override fun updateNBT(nbt: JsonObject) {
        require(nbt.size<=64)
        val emitting=nbt["emitting"]?.let {require(it is Byte && it in 0..1);it.toInt()==1} ?: false
        val color=nbt["color"]?.let {require(it is Int);Math.floorMod(it,18)}
        value=Visuals(emitting,color)
    }
    override fun toNbt(nbt: MutableJsonObject) {val snapshot=value;nbt["emitting"]=if(snapshot.emitting)1.toByte() else 0.toByte();snapshot.color?.let {nbt["color"]=it}}
}
