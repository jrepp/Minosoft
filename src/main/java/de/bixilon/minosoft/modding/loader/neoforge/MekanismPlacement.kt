/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.blocks.types.fluid.FluidBlock
import de.bixilon.minosoft.data.registries.blocks.types.fluid.FluidHolder
import de.bixilon.minosoft.data.registries.fluid.fluids.WaterFluid
import de.bixilon.minosoft.data.registries.fluid.fluids.LavaFluid
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.modding.runtime.content.ContentBlock
import de.bixilon.minosoft.modding.runtime.content.ContentPlacementRules

/** Pinned AttributeStateFacing PLAYER_LOCATION and IStateFluidLoggable rules. */
object MekanismPlacement {
    fun facing(yaw: Float, pitch: Float, vertical: Boolean): String {
        require(yaw.isFinite() && pitch.isFinite())
        if (vertical) {
            val height = Math.round(pitch)
            if (height>=65) return "up"
            if (height<=-65) return "down"
        }
        val scaled = yaw*4f/360f
        require(scaled.isFinite())
        val value = scaled.toDouble()+.5
        val truncated = value.toInt()
        val side = (if (value<truncated.toDouble()) truncated-1 else truncated) and 3
        return arrayOf("north","east","south","west")[side]
    }

    fun register(owner: String, catalog: RemoteRegistryCatalog): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            for (definition in catalog.blocks) {
                val id = ResourceLocation.of(definition.id)
                if (id !in NeoForgeMachineAdapter.INTERACTIVE_MACHINES) continue
                scope.own(ContentPlacementRules.register(owner,id) { context ->
                    val block = context.block as? ContentBlock ?: return@register null
                    val rotation = context.session.player.physics.rotation
                    val defaults = block.states.default.properties.mapKeys { it.key.name }.mapValues { it.value.toString() }.toMutableMap()
                    val cube = id.path.endsWith("_energy_cube")
                    if (defaults.containsKey("facing")) defaults["facing"] = facing(rotation.yaw,rotation.pitch,cube)
                    if (defaults.containsKey("fluid_logged")) {
                        val existing = context.session.world[context.position]
                        val fluid = (existing?.block as? FluidHolder)?.fluid
                        val source = existing?.block !is FluidBlock || existing.properties[FluidBlock.LEVEL]==0
                        defaults["fluid_logged"] = if (!source) "empty" else when(fluid) {
                            is WaterFluid -> "water"
                            is LavaFluid -> "lava"
                            else -> "empty"
                        }
                    }
                    block.state(defaults)
                })
            }
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
