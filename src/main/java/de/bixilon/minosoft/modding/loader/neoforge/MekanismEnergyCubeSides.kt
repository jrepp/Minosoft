/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

/** RenderEnergyCubeItem side states in RelativeSide ordinal order. */
object MekanismEnergyCubeSides {
    val names: List<String> = listOf("front", "left", "right", "back", "top", "bottom")

    fun read(nbt: Map<String, Any>, creative: Boolean): IntArray {
        val raw = nbt["neoforge:attachments"] ?: return defaults(creative)
        val attachments = raw as? Map<*, *> ?: throw IllegalArgumentException("Invalid item attachments")
        require(attachments.size <= 64)
        val configRaw = attachments["mekanism:side_config"] ?: return defaults(creative)
        val config = configRaw as? Map<*, *> ?: throw IllegalArgumentException("Invalid cube side configuration")
        require(config.size <= 32)
        val stored = config["config0"] ?: return defaults(creative)
        val data = stored as? IntArray ?: throw IllegalArgumentException("Expected energy side int array")
        require(data.size == 6)
        return IntArray(6) { index ->
            // DataType.byIndexStatic uses modular ordinal decoding upstream.
            when (Math.floorMod(data[index], 10)) {
                0 -> 0
                4, 5, 6, 7 -> 2
                else -> 1
            }
        }
    }

    private fun defaults(creative: Boolean) = IntArray(6) { if (creative || it == 0) 2 else 1 }
}
