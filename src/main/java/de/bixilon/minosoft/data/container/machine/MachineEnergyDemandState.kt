/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import java.math.BigDecimal
import java.math.BigInteger

/** Acknowledged adjustable demand in the snapshot's explicit energy quantum per tick. */
data class MachineEnergyDemandState(val value: BigInteger, val maximum: BigInteger) {
    init { require(maximum.signum() >= 0 && maximum.bitLength() <= 128 && value.signum() >= 0 && value <= maximum) }

    fun parse(text: String, decimalPlaces: Int): BigInteger? {
        if (decimalPlaces !in 0..8 || text.length !in 1..48 || !DECIMAL.matches(text)) return null
        val number = BigDecimal(text)
        if (number.scale() > decimalPlaces) return null
        return number.movePointRight(decimalPlaces).toBigIntegerExact().takeIf { it <= maximum }
    }
    private companion object { val DECIMAL = Regex("[0-9]{1,39}(\\.[0-9]{1,8})?") }
}
