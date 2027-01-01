/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class MachineAccessStateTest {
    @Test fun `acknowledged trust rows detach their caller storage and stay immutable`() {
        val source=mutableListOf("Visitor")
        val state=MachineAccessState(null,"",MachineAccessMode.PUBLIC,false,source)
        source[0]="Other";assertEquals(listOf("Visitor"),state.trustedPlayers)
        assertFails {(state.trustedPlayers as MutableList<String>).add("Injected")}
    }
    @Test fun `oversized policy snapshots reject before copying`() {
        assertFails {MachineAccessState(null,"a".repeat(39),MachineAccessMode.PUBLIC,false,emptyList())}
        assertFails {MachineAccessState(null,"",MachineAccessMode.PUBLIC,false,List(1025){"Visitor"})}
        assertFails {MachineAccessState(null,"",MachineAccessMode.PUBLIC,false,listOf("a".repeat(39)))}
    }
}
