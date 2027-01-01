/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import java.math.BigInteger
import java.math.MathContext

/** Exact canonical NeoForge energy attachment; no source gameplay or electrical conversion runs here. */
object MekanismEnergyCubeContents {
    private val pattern = Regex("[0-9]{1,20}(\\.[0-9]{1,4})?")
    private val maximum = BigInteger("184467440737095516159999")

    fun stored(nbt: Map<String,Any>): BigInteger {
        val raw = nbt["neoforge:attachments"] ?: return BigInteger.ZERO
        val attachments = raw as? Map<*,*> ?: throw IllegalArgumentException("Invalid item attachments")
        require(attachments.size <= 64)
        val entriesRaw = attachments["mekanism:energy_containers"] ?: return BigInteger.ZERO
        val entries = entriesRaw as? List<*> ?: throw IllegalArgumentException("Invalid energy containers")
        require(entries.size <= 1) { "Expected one cube energy container" }
        if (entries.isEmpty()) return BigInteger.ZERO
        val entry = entries.single() as? Map<*,*> ?: throw IllegalArgumentException("Invalid energy container")
        require(entry.size <= 16)
        val index = entry["Container"]
        require(index is Byte || index is Short || index is Int || index is Long)
        require((index as Number).toLong() == 0L) { "Invalid cube energy container index" }
        val value = entry["stored"] ?: return BigInteger.ZERO
        require(value is String && value.length <= 25 && pattern.matches(value)) { "Invalid stored cube energy" }
        return value.toBigDecimal().movePointRight(4).toBigIntegerExact().also { require(it in BigInteger.ZERO..maximum) }
    }

    fun scale(nbt: Map<String,Any>, capacity: BigInteger): Float {
        require(capacity.signum() > 0 && capacity <= maximum)
        return stored(nbt).min(capacity).toBigDecimal().divide(capacity.toBigDecimal(),MathContext.DECIMAL64).toFloat()
    }
}
