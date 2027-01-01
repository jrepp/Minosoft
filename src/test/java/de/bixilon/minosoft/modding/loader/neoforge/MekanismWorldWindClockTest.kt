/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class MekanismWorldWindClockTest {
    @Test fun `visual rotation accumulates complete ticks and agrees across different draw frequencies`() {
        val fast=MekanismWorldWindClock(); val sparse=MekanismWorldWindClock()
        fast.sample(0.0,true,14f,false); sparse.sample(0.0,true,14f,false)
        repeat(80) { fast.sample((it+1)/4.0,true,14f,false) }
        assertEquals(280f,sparse.sample(20.0,true,14f,false),.0001f)
        assertEquals(fast.angle,sparse.angle,.0001f)
        assertEquals(60f,sparse.sample(30.0,true,14f,false),.0001f)
        val fine=MekanismWorldWindClock(); val coarse=MekanismWorldWindClock()
        fine.sample(0.0,true,14.833333f,false); coarse.sample(0.0,true,14.833333f,false)
        repeat(1000) { fine.sample((it+1)/50.0,true,14.833333f,false) }
        assertEquals(fine.angle,coarse.sample(20.0,true,14.833333f,false),.0001f)
    }
    @Test fun `inactive paused and rolled back clocks do not catch up rotation`() {
        val clock=MekanismWorldWindClock()
        clock.sample(0.0,true,10f,false); assertEquals(100f,clock.sample(10.0,true,10f,false))
        assertEquals(100f,clock.sample(20.0,false,10f,false))
        assertEquals(100f,clock.sample(100.0,true,10f,false))
        assertEquals(110f,clock.sample(101.0,true,10f,false))
        assertEquals(110f,clock.sample(102.0,true,10f,true))
        assertEquals(110f,clock.sample(200.0,true,10f,false))
        assertEquals(120f,clock.sample(201.0,true,10f,false))
        assertEquals(120f,clock.sample(1.0,true,10f,false))
        assertEquals(130f,clock.sample(2.0,true,10f,false))
    }
    @Test fun `clock rejects nonfinite input and reduces large elapsed phases before multiplication`() {
        val clock=MekanismWorldWindClock()
        for (ticks in listOf(-1.0,Double.NaN,Double.POSITIVE_INFINITY)) assertFailsWith<IllegalArgumentException> { clock.sample(ticks,true,14f,false) }
        assertFailsWith<IllegalArgumentException> { clock.sample(1.0,true,Float.NaN,false) }
        clock.sample(0.0,true,Float.MAX_VALUE,false)
        assertTrue(clock.sample(1e12,true,Float.MAX_VALUE,false).isFinite())
    }
}
