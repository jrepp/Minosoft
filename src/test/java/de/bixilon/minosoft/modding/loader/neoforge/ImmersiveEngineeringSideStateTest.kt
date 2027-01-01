/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.*

class ImmersiveEngineeringSideStateTest {
    @Test fun `pinned defaults and complete updates remain detached and invalid candidates do not publish`() {
        val expected = listOf(listOf(0,1,0,0,0,0),List(6) { 2 },listOf(1,0,0,0,0,0),listOf(2,1,2,2,2,2),listOf(2,1,0,0,0,0))
        for((index, kind) in ImmersiveEngineeringSideState.Kind.entries.withIndex()) {
            val initial = ImmersiveEngineeringSideState.initial(kind)
            assertEquals(expected[index], initial.selection().toList())
            initial.selection()[0] = 99
            assertEquals(expected[index], initial.selection().toList())
            assertSame(initial, initial.update(mapOf("unrelated" to true)))
        }
        val cap = ImmersiveEngineeringSideState.initial(ImmersiveEngineeringSideState.Kind.CAPACITOR)
        val next = cap.update((0..5).associate { "sideConfig_$it" to it%3 })
        assertEquals(listOf(0,1,2,0,1,2),next.selection().toList())
        assertFails { next.update(mapOf("sideConfig_0" to 1)) }
        assertFails { next.update((0..5).associate { "sideConfig_$it" to if(it == 5) 3 else 0 }) }
        assertEquals(listOf(0,1,2,0,1,2),next.selection().toList())
        val pump = ImmersiveEngineeringSideState.initial(ImmersiveEngineeringSideState.Kind.PUMP)
        val array = intArrayOf(2,0,1,2,1,0)
        val changed = pump.update(mapOf("sideConfig" to array)); array[0] = 99
        assertEquals(listOf(2,0,1,2,1,0),changed.selection().toList())
        assertFails { pump.update(mapOf("sideConfig" to intArrayOf(0,1))) }
        val barrel = ImmersiveEngineeringSideState.initial(ImmersiveEngineeringSideState.Kind.BARREL)
        assertEquals(listOf(1,2,0,0,0,0),barrel.update(mapOf("sideConfig" to intArrayOf(1,2))).selection().toList())
        val placer = ImmersiveEngineeringSideState.initial(ImmersiveEngineeringSideState.Kind.PLACER)
        val sides = listOf("down","up","north","south","west","east").associateWith { 2 }
        assertEquals(List(6) { 2 },placer.update(mapOf("sideConfig" to sides)).selection().toList())
        assertFails { placer.update(mapOf("sideConfig" to (sides + mapOf("up" to 1.5)))) }
    }
}
