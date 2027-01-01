/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container.processing

import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MachineQuantityLabelsTest {
    @Test fun `wide acknowledged quantities fit paired sidebar labels without changing exact gauge values`() {
        assertEquals("64000",MachineQuantityLabels.format(BigInteger.valueOf(64000)))
        assertEquals("9.223E+18",MachineQuantityLabels.format(BigInteger.valueOf(Long.MAX_VALUE)))
        for(value in listOf(BigInteger.ZERO,BigInteger.valueOf(Long.MAX_VALUE),BigInteger.ONE.shiftLeft(128)-BigInteger.ONE)) assertTrue(MachineQuantityLabels.format(value).length <= 9)
        assertEquals("12.3456",MachineQuantityLabels.format(BigInteger.valueOf(123456),4))
    }
}
