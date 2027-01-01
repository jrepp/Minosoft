/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.data.direction.Directions

/** Strict translation of the pinned source's three side-configuration NBT representations. */
class ImmersiveEngineeringSideState private constructor(val kind: Kind, private val modes: IntArray) {
    enum class Kind { CAPACITOR, CREATIVE_CAPACITOR, PUMP, PLACER, BARREL }
    fun selection(): IntArray = modes.copyOf()
    fun update(nbt: JsonObject): ImmersiveEngineeringSideState {
        fun mode(raw: Any?): Int {
            require(raw is Int && raw in 0..2) { "Invalid IE side configuration ordinal." }
            return raw
        }
        val candidate = when(kind) {
            Kind.CAPACITOR, Kind.CREATIVE_CAPACITOR -> {
                if((0..5).none { nbt.containsKey("sideConfig_$it") }) return this
                IntArray(6) { mode(nbt["sideConfig_$it"]) }
            }
            Kind.PUMP, Kind.BARREL -> {
                if(!nbt.containsKey("sideConfig")) return this
                val array = nbt["sideConfig"]; require(array is IntArray)
                require(if(kind == Kind.PUMP) array.size == 6 else array.size in 2..6)
                IntArray(6) { if(it < array.size) mode(array[it]) else 0 }
            }
            Kind.PLACER -> {
                if(!nbt.containsKey("sideConfig")) return this
                val values = nbt["sideConfig"]; require(values is Map<*, *> && values.size == 6)
                IntArray(6) { mode(values[Directions.VALUES[it].name.lowercase()]) }
            }
        }
        return ImmersiveEngineeringSideState(kind, candidate)
    }
    companion object {
        fun initial(kind: Kind): ImmersiveEngineeringSideState {
            val modes = when(kind) {
                Kind.CAPACITOR -> intArrayOf(0,1,0,0,0,0)
                Kind.CREATIVE_CAPACITOR -> IntArray(6) { 2 }
                Kind.PUMP -> intArrayOf(1,0,0,0,0,0)
                Kind.PLACER -> intArrayOf(2,1,2,2,2,2)
                Kind.BARREL -> intArrayOf(2,1,0,0,0,0)
            }
            return ImmersiveEngineeringSideState(kind, modes)
        }
    }
}
