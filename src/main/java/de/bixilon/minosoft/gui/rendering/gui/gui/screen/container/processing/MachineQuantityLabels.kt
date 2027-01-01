/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

/** Compact display only; gauges and tooltips retain the exact acknowledged quantity. */
internal object MachineQuantityLabels {
    fun format(value: BigInteger, decimals: Int = 0): String {
        require(decimals in 0..8)
        val amount = BigDecimal(value,decimals).stripTrailingZeros()
        val plain = amount.toPlainString()
        return if(plain.length <= 9) plain else amount.round(MathContext(4)).stripTrailingZeros().toEngineeringString()
    }
}
