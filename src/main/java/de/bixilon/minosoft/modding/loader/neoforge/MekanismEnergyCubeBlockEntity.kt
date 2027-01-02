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
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** Reduced upstream update tags become immutable model selection; no machine simulation runs here. */
class MekanismEnergyCubeBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), MekanismPortHost {
    private data class Snapshot(val data: IntArray, val scale: Float, val ports: de.bixilon.minosoft.data.container.machine.MachinePortConfiguration?)
    @Volatile private var snapshot = Snapshot(IntArray(6) { if (it == 0) 4 else 1 }, 0f, null)
    val energyScale get() = snapshot.scale

    override fun createRenderer(context: de.bixilon.minosoft.gui.rendering.RenderContext): de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderer? {
        val tier = state.block.identifier.path.removeSuffix("_energy_cube")
        return de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.AnimatedTexturedBlockEntityRenderer(
            this, context, MekanismEnergyCore.mesh(context, tier, 1f), { energyScale },
        ) { MekanismEnergyCore.pose(de.bixilon.minosoft.util.RenderAnimationClock.ticks()) }
    }

    override fun portConfiguration(): de.bixilon.minosoft.data.container.machine.MachinePortConfiguration? = snapshot.ports

    fun sideStates(): IntArray {
        val data = snapshot.data
        // The world ConfigInfo registers INPUT, OUTPUT and INPUT_OUTPUT slot info only.
        return IntArray(6) { when (data[it]) { 1 -> 1; 4, 7 -> 2; else -> 0 } }
    }

    @Synchronized
    override fun updateNBT(nbt: JsonObject) = update(if (Mekanism21.active(session)) Mekanism21.blockData(nbt) else nbt)

    private fun update(nbt: JsonObject) {
        require(nbt.size <= 64)
        val previous = snapshot
        val data = previous.data.copyOf()
        var ports = previous.ports
        nbt["componentConfig"]?.let { raw ->
            val config = raw as? Map<*, *> ?: throw IllegalArgumentException("Invalid cube component configuration")
            require(config.size <= 32)
            config["config0"]?.let { value ->
                val sides = value as? IntArray ?: throw IllegalArgumentException("Expected cube side int array")
                require(sides.size <= 6)
                for (index in sides.indices) data[index] = Math.floorMod(sides[index], 10)
                ports = if (sides.size == 6) MekanismPortControl.configuration(data) else null
            }
        }
        val scale = nbt["scale"]?.let { value ->
            require(value is Number)
            value.toFloat().also { require(it.isFinite() && it in 0f..1f) }
        } ?: previous.scale
        snapshot = Snapshot(data, scale, ports)
    }

    override fun toNbt(nbt: MutableJsonObject) {
        val state = snapshot
        nbt["componentConfig"] = mapOf("config0" to state.data.copyOf())
        nbt["scale"] = state.scale
    }
}
