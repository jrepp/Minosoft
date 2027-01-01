/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragmentState
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Replicated source device part ownership only; formation, storage and interaction remain remote. */
class ImmersiveEngineeringFragmentBlockEntity(session: PlaySession,position: BlockPosition,state: BlockState,
    private val kind: Kind) : BlockEntity(session,position,state), ModelFragmentState {
    enum class Kind { VERTICAL, METER, TESLA, DESK }
    @Volatile private var dummy=if(state.block.identifier.path in setOf("transformer","transformer_hv") && state.properties.any { it.key.name=="multiblockslave" && it.value.toString()=="true" }) 1 else 0
    override fun modelFragmentCell(): ModelFragments.Cell {
        val slave=state.properties.any { it.key.name=="multiblockslave" && it.value.toString()=="true" }
        return when(kind) {
            Kind.VERTICAL -> ModelFragments.Cell(0,dummy,0)
            Kind.METER -> ModelFragments.Cell(0,if(slave) 0 else -1,0)
            Kind.TESLA -> ModelFragments.Cell(0,0,if(slave) -1 else 0)
            Kind.DESK -> ModelFragments.Cell(if(slave) 1 else 0,0,0)
        }
    }
    @Synchronized override fun updateNBT(nbt: JsonObject) {
        if(kind!=Kind.VERTICAL || !nbt.containsKey("dummy")) return
        val candidate=nbt["dummy"];require(candidate is Int && candidate in 0..2)
        dummy=candidate
    }
    companion object {
        fun register(owner: String): AutoCloseable {
            val scope=ModRegistrationScope()
            try {
                val definitions=mapOf("sample_drill" to Kind.VERTICAL,"blastfurnace_preheater" to Kind.VERTICAL,
                    "transformer" to Kind.VERTICAL,"transformer_hv" to Kind.VERTICAL,
                    "current_transformer" to Kind.METER,"tesla_coil" to Kind.TESLA,"circuit_table" to Kind.DESK)
                for((id,kind) in definitions) scope.own(ContentBlockEntities.register(owner,ResourceLocation.of("immersiveengineering:$id")) { session,pos,state ->
                    ImmersiveEngineeringFragmentBlockEntity(session,pos,state,kind)
                })
                return scope
            } catch(error: Throwable) {
                try { scope.close() } catch(cleanup: Throwable) { error.addSuppressed(cleanup) }
                throw error
            }
        }
    }
}
