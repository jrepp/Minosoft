/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

/** Exact 1.20.4 NeoForge item attachment and upstream 1,400-stage liquid geometry. */
object MekanismFluidTankContents {
    data class Filled(val fluid: String, val amount: Int) {
        fun top(capacity: Int): Float {
            require(capacity > 0)
            val ratio = amount.toFloat() / capacity
            val stage = minOf(1399, (ratio * 1399).toInt())
            return 0.124f + 0.75225f * (stage / 1400f)
        }
    }

    fun read(nbt: Map<String, Any>): Filled? {
        val attachmentValue = nbt["neoforge:attachments"] ?: return null
        val attachments = attachmentValue as? Map<*, *> ?: throw IllegalArgumentException("Invalid item attachments.")
        require(attachments.size <= 64)
        val tankValue = attachments["mekanism:fluid_tanks"] ?: return null
        val tanks = tankValue as? List<*> ?: throw IllegalArgumentException("Invalid fluid tank attachment.")
        require(tanks.size <= 1) { "Expected one fluid tank." }
        if (tanks.isEmpty()) return null
        val tank = tanks.single() as? Map<*, *> ?: throw IllegalArgumentException("Invalid fluid tank record.")
        require(integer(tank["Tank"]) == 0L) { "Invalid fluid tank index." }
        val storedValue = tank["stored"] ?: return null
        val stored = storedValue as? Map<*, *> ?: throw IllegalArgumentException("Invalid stored fluid.")
        val name = stored["FluidName"] as? String ?: throw IllegalArgumentException("Missing fluid identity.")
        require(name.length in 3..128 && name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+".toRegex()))
        val amount = integer(stored["Amount"])
        require(amount in 0..Int.MAX_VALUE.toLong()) { "Invalid fluid amount." }
        return if (amount == 0L || name == "minecraft:empty") null else Filled(name, amount.toInt())
    }

    private fun integer(value: Any?): Long {
        require(value is Byte || value is Short || value is Int || value is Long) { "Expected integral fluid data." }
        return (value as Number).toLong()
    }
}
