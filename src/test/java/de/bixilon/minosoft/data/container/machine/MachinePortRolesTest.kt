/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MachinePortRolesTest {
    @Test fun `route purpose and permissions are detached immutable snapshots`() {
        val modes = MutableList(6) { MachinePortMode.BIDIRECTIONAL }
        val roles = MutableList(6) { MachinePortRole.PRIMARY_OUTPUT }
        val config = MachinePortConfiguration(ResourceLocation.of("test:items"),modes,MachinePortKind.ITEM,roles)
        modes[0] = MachinePortMode.DISABLED;roles[0] = MachinePortRole.GENERAL
        assertEquals(config.modes[0],MachinePortMode.BIDIRECTIONAL)
        assertEquals(config.roles[0],MachinePortRole.PRIMARY_OUTPUT)
        assertFailsWith<UnsupportedOperationException> { (config.roles as MutableList<MachinePortRole>).clear() }
    }
    @Test fun `role lengths are rejected before copying unbounded input`() {
        val oversized = object : AbstractList<MachinePortRole>() {
            override val size = 1_000_000
            override fun get(index: Int): MachinePortRole = error("Invalid role input must not be traversed")
        }
        assertFailsWith<IllegalArgumentException> { MachinePortConfiguration(ResourceLocation.of("test:items"),List(6) { MachinePortMode.INPUT },MachinePortKind.ITEM,oversized) }
        assertFailsWith<IllegalArgumentException> { MachinePortConfiguration(ResourceLocation.of("test:items"),List(5) { MachinePortMode.INPUT }) }
    }
    @Test fun `automatic output snapshots copy inputs and reject unbounded domains before traversal`() {
        val domain = ResourceLocation.of("test:items")
        val mutable = mutableMapOf(domain to false)
        val state = MachineEjectionState(mutable)
        mutable[domain] = true
        assertEquals(state.enabled[domain],false)
        assertFailsWith<UnsupportedOperationException> { (state.enabled as MutableMap<ResourceLocation,Boolean>).clear() }
        val oversized = object : AbstractMap<ResourceLocation,Boolean>() {
            override val size = 1_000_000
            override val entries: Set<Map.Entry<ResourceLocation,Boolean>> get() = error("Invalid domain input must not be traversed")
        }
        assertFailsWith<IllegalArgumentException> { MachineEjectionState(oversized) }
    }

}
