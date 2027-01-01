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
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariantState
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Replicated face appearance only. Storage and transfer remain owned by the authority. */
class ImmersiveEngineeringSideBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState,
    kind: ImmersiveEngineeringSideState.Kind) : BlockEntity(session, position, state), ModelPartVariantState {
    @Volatile private var sides = ImmersiveEngineeringSideState.initial(kind)
    override fun modelPartSelection(): IntArray = sides.selection()
    @Synchronized override fun updateNBT(nbt: JsonObject) { sides = sides.update(nbt) }

    companion object {
        fun register(owner: String): AutoCloseable {
            val scope = ModRegistrationScope()
            try {
                val definitions = mapOf(
                    "capacitor_lv" to ImmersiveEngineeringSideState.Kind.CAPACITOR, "capacitor_mv" to ImmersiveEngineeringSideState.Kind.CAPACITOR, "capacitor_hv" to ImmersiveEngineeringSideState.Kind.CAPACITOR,
                    "capacitor_creative" to ImmersiveEngineeringSideState.Kind.CREATIVE_CAPACITOR, "fluid_pump" to ImmersiveEngineeringSideState.Kind.PUMP,
                    "fluid_placer" to ImmersiveEngineeringSideState.Kind.PLACER, "wooden_barrel" to ImmersiveEngineeringSideState.Kind.BARREL, "metal_barrel" to ImmersiveEngineeringSideState.Kind.BARREL,
                )
                for((id, kind) in definitions) scope.own(ContentBlockEntities.register(owner, ResourceLocation.of("immersiveengineering:$id")) { session, pos, state ->
                    ImmersiveEngineeringSideBlockEntity(session, pos, state, kind)
                })
                return scope
            } catch(error: Throwable) {
                try { scope.close() } catch(cleanup: Throwable) { error.addSuppressed(cleanup) }
                throw error
            }
        }
    }
}
