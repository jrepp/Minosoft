/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineRedstoneMode
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.Test

class MekanismRedstoneControlTest {
    @Test
    fun `source modes normalize explicitly and reject unknown identities`() {
        assertEquals((0L..3L).map(MekanismRedstoneControl::mode),
            listOf(MachineRedstoneMode.IGNORED, MachineRedstoneMode.HIGH, MachineRedstoneMode.LOW, MachineRedstoneMode.PULSE))
        for (invalid in listOf(-1L, 4L, Long.MAX_VALUE, Long.MIN_VALUE)) {
            assertFailsWith<IllegalArgumentException> { MekanismRedstoneControl.mode(invalid) }
        }
    }
}
