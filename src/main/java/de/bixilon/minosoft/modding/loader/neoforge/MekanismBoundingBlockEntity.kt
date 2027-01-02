/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.MutableJsonObject
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.types.properties.InteractBlockHandler
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.input.interaction.InteractionResults
import de.bixilon.minosoft.modding.runtime.content.ContentBlock
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Replicated single-hop bounding references end here; native use still sends the ordinary target packet. */
class MekanismBoundingBlockEntity private constructor(session: PlaySession,position: BlockPosition,state: BlockState,private val gate: QuiescentCallback<Unit>) : BlockEntity(session,position,state), InteractBlockHandler {
    @Volatile private var main: BlockPosition? = null
    override fun updateNBT(nbt: JsonObject) = update(if (Mekanism21.active(session)) Mekanism21.blockData(nbt) else nbt)

    private fun update(nbt: JsonObject) {
        require(nbt.size<=64)
        if(!nbt.containsKey("main"))return
        val raw=nbt["main"];require(raw is Map<*,*> && raw.size<=3 && raw.keys.all {it in setOf("X","Y","Z")})
        fun coordinate(key:String):Int {val value=raw[key];require(value is Int);return value}
        val x=coordinate("X");val y=coordinate("Y");val z=coordinate("Z")
        require(x in -BlockPosition.MAX_X..BlockPosition.MAX_X && z in -BlockPosition.MAX_Z..BlockPosition.MAX_Z && y in BlockPosition.MIN_Y..BlockPosition.MAX_Y)
        require(kotlin.math.abs(x.toLong()-position.x)<=16L && kotlin.math.abs(y.toLong()-position.y)<=16L && kotlin.math.abs(z.toLong()-position.z)<=16L)
        val candidate=BlockPosition(x,y,z);require(candidate!=position)
        main=candidate
    }
    override fun toNbt(nbt: MutableJsonObject){main?.let {nbt["main"]=mapOf("X" to it.x,"Y" to it.y,"Z" to it.z)}}
    override fun interact(session: PlaySession,target: BlockTarget,hand: Hands,stack: ItemStack?):InteractionResults = gate.invoke {
        if(session!==this.session || target.blockPosition!=position)return@invoke InteractionResults.INVALID
        val root=main ?: return@invoke InteractionResults.FAILED
        val block=session.world[root]?.block as? ContentBlock ?: return@invoke InteractionResults.FAILED
        if(block.definition.consumesInteraction && !session.player.isSneaking)InteractionResults.SUCCESS else InteractionResults.IGNORED
    } ?: InteractionResults.IGNORED
    companion object {
        fun register(owner:String):AutoCloseable {
            val gate=QuiescentCallback(Unit)
            val registration=try {ContentBlockEntities.register(owner,ResourceLocation.of("mekanism:bounding_block")) {session,position,state ->MekanismBoundingBlockEntity(session,position,state,gate)}}catch(failure:Throwable){gate.close();throw failure}
            return AutoCloseable {try {gate.close()}finally {registration.close()}}
        }
    }
}
