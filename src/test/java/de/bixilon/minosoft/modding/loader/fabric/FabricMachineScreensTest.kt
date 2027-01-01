/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.fabric

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FabricMachineScreensTest {
    @Test
    fun `native energy rates reject negative amounts and preserve zero output`() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineScreenSnapshot(1, energyProductionPerTick = (-1L).toBigInteger()) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineScreenSnapshot(1, maxEnergyOutputPerTick = (-1L).toBigInteger()) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineScreenSnapshot(1, energyPotentialPerTick = (-1L).toBigInteger()) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineScreenSnapshot(1, energyPotentialPerTick = java.math.BigInteger.ONE.shiftLeft(128)) }
        assertEquals(7L.toBigInteger(), MachineScreenSnapshot(1, energyPotentialPerTick = 7L.toBigInteger()).energyPotentialPerTick)
        assertEquals(0L.toBigInteger(), MachineScreenSnapshot(1, energyProductionPerTick = 0L.toBigInteger()).energyProductionPerTick)
    }

    @Test
    fun `wide gauges preserve exact quantities and finite fractions across 128 bit bounds`() {
        val maximum = java.math.BigInteger.ONE.shiftLeft(128) - java.math.BigInteger.ONE
        val full = MachineGaugeState(maximum, maximum)
        assertEquals(1f, full.progress)
        assertTrue(MachineGaugeState(java.math.BigInteger.ONE, maximum).progress.isFinite())
        val creative = java.math.BigInteger("184467440737095516159999")
        assertEquals(creative, MachineScreenSnapshot(1, energy = MachineGaugeState(creative, creative), maxEnergyOutputPerTick = creative).energy?.capacity)
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineGaugeState(creative + java.math.BigInteger.ONE, creative) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineGaugeState(java.math.BigInteger.ZERO, maximum + java.math.BigInteger.ONE) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineScreenSnapshot(1, energyInputPerTick = maximum + java.math.BigInteger.ONE) }
    }

    @Test
    fun `state accepts only newer synchronized revisions`() {
        val state = SynchronizedMachineScreenState(MachineScreenSnapshot(4, energy = MachineGaugeState(20, 100)))
        assertFalse(state.update(MachineScreenSnapshot(4, energy = MachineGaugeState(30, 100))))
        assertFalse(state.update(MachineScreenSnapshot(3, energy = MachineGaugeState(30, 100))))
        assertTrue(state.update(MachineScreenSnapshot(5, energy = MachineGaugeState(30, 100))))
        assertEquals(30L.toBigInteger(), state.snapshot.energy?.value)
    }

    @Test
    fun `snapshot validates bounded tank values and unique ids`() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            MachineScreenSnapshot(
                1,
                tanks = listOf(
                    MachineTankState("water", null, 1, 100),
                ),
            )
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            MachineScreenSnapshot(
                1,
                tanks = listOf(
                    MachineTankState("water", null, 0, 100),
                    MachineTankState("water", null, 0, 100),
                ),
            )
        }
    }
    @Test
    fun `machine energy metadata declares domain and raw quantum independently of display precision`() {
        val units=de.bixilon.minosoft.modding.api.energy.EnergyUnits
        val snapshot=MachineScreenSnapshot(1,energyUnit=units.JOULE,energyDecimalPlaces=4,energyDomain=units.ELECTRICAL)
        assertEquals(units.jouleQuanta(4),snapshot.energyQuantityUnit)
        assertEquals(null,MachineScreenSnapshot(1,energyUnit=units.JOULE,energyDecimalPlaces=4).energyQuantityUnit)
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineScreenSnapshot(1,energyDomain=units.ELECTRICAL) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { MachineScreenSnapshot(1,energyUnit=units.JOULE,energyDomain=units.ELECTRICAL,energyDecimalPlaces=Int.MAX_VALUE) }
    }

}
