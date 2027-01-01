/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel

/** Per-face packed light minima; this does not create a world light source. */
data class ModelLighting(val block: Int = 0,val sky: Int = 0,val ambientOcclusion: Boolean = true) {
    init { require(block in 0..15 && sky in 0..15) { "Model light channels must be in 0..15" } }
    val hasMinimum = block != 0 || sky != 0
    fun apply(raw: Int): Int {
        require(raw in 0..255)
        if(!hasMinimum) return raw
        return LightLevel(maxOf(raw and 15,block),maxOf(raw ushr 4,sky)).index
    }
    fun json(): Map<String,Any> = mapOf("block" to block,"sky" to sky,"ambient_occlusion" to ambientOcclusion)
    companion object {
        const val FIELD = "minosoft:lighting"
        val DEFAULT = ModelLighting()
        fun read(raw: Any?): ModelLighting {
            if(raw == null) return DEFAULT
            require(raw is Map<*,*> && raw.keys.all { it in setOf("block","sky","ambient_occlusion") })
            fun channel(key: String): Int {
                val value = raw[key] ?: return 0
                require(value is Byte || value is Short || value is Int || value is Long)
                val exact = (value as Number).toLong();require(exact in 0L..15L)
                return exact.toInt()
            }
            val ao = raw["ambient_occlusion"] ?: true;require(ao is Boolean)
            return ModelLighting(channel("block"),channel("sky"),ao)
        }
    }
}
