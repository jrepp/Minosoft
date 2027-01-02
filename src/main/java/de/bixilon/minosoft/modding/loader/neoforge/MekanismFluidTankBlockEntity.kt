/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.MutableJsonObject
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.ContainedFluidBlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.ContainedFluidVolume
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture

/** Original reduced update tags end here; world renderers receive bounded native fluid volumes only. */
class MekanismFluidTankBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    private data class Fluid(val name: String, val amount: Int) {
        fun tag(): Map<String, Any> = mapOf("FluidName" to name, "Amount" to amount)
    }
    private data class Snapshot(val fluid: Fluid?, val valve: Fluid?, val scale: Float, val volumes: List<ContainedFluidVolume>)
    @Volatile private var snapshot = Snapshot(null, null, 0f, emptyList())
    fun volumes(): List<ContainedFluidVolume> = snapshot.volumes
    override fun createRenderer(context: RenderContext) = ContainedFluidBlockEntityRenderer(this, context, ::volumes)

    @Synchronized override fun updateNBT(nbt: JsonObject) = update(if (Mekanism21.active(session)) Mekanism21.blockData(nbt) else nbt)

    private fun update(nbt: JsonObject) {
        require(nbt.size <= 64)
        val previous = snapshot
        val fluid = if (nbt.containsKey("fluid")) readFluid(nbt["fluid"]) else previous.fluid
        val valve = if (nbt.containsKey("valve")) readFluid(nbt["valve"]) else previous.valve
        val scale = if (nbt.containsKey("scale")) {
            val raw = nbt["scale"]; require(raw is Number)
            raw.toFloat().also { require(it.isFinite() && it in 0f..1f) }
        } else previous.scale
        val stage = minOf(1399, (scale * 1399).toInt())
        val centerStage = if (fluid?.name == "mekanism:steam" || fluid?.name == "mekanism:flowing_steam") 1399 else stage
        val volumes = buildList {
            if (scale > 0f) fluid?.let { volume(it, .135f, .12375f, .124f + .75225f * (centerStage / 1400f), .865f, false, scale) }?.let(::add)
            valve?.let { volume(it, .3225f, .12375f + .7525f * (stage / 1400f), .87625f, .6775f, true, scale) }?.let(::add)
        }
        snapshot = Snapshot(fluid, valve, scale, volumes)
    }

    private fun volume(fluid: Fluid, min: Float, bottom: Float, top: Float, max: Float, flowing: Boolean, scale: Float): ContainedFluidVolume? {
        val split = fluid.name.split(':', limit = 2)
        val name = "${split[0]}:${split[1].removePrefix("flowing_")}"
        if (flowing && name == "mekanism:steam") return null
        val material = MekanismFluidTankWorldModels.materials[name] ?: return null
        val texture = if (!flowing) material.texture else material.texture.removeSuffix("_still") + "_flow"
        return ContainedFluidVolume(Vec3f(min,bottom,min),Vec3f(max,top,max),ResourceLocation.of(texture).texture(),
            RGBAColor((material.tint shl 8) or if (name == "mekanism:steam") (minOf(1f, scale + .2f) * 255).toInt() else 255), top = !flowing, flowing = flowing, emission = if (name == "minecraft:lava") 15 else 0)
    }

    private fun readFluid(raw: Any?): Fluid? {
        require(raw is Map<*, *> && raw.size <= 16)
        if (raw.isEmpty()) return null
        val name = raw["FluidName"]; require(name is String && name.length in 3..128 && NAME.matches(name))
        val amount = raw["Amount"]; require(amount is Byte || amount is Short || amount is Int || amount is Long)
        val count = (amount as Number).toLong(); require(count in 0..Int.MAX_VALUE.toLong())
        return if (count == 0L || name == "minecraft:empty") null else Fluid(name, count.toInt())
    }

    override fun toNbt(nbt: MutableJsonObject) {
        val value = snapshot
        nbt["fluid"] = value.fluid?.tag() ?: emptyMap<String, Any>()
        nbt["valve"] = value.valve?.tag() ?: emptyMap<String, Any>()
        nbt["scale"] = value.scale
    }
    companion object { private val NAME = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+") }
}
