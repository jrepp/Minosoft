/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.graph

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WorldViewDistanceTest {
    @Test
    fun `native and distant geometry sharing depth retain a common enclosing far plane`() {
        assertEquals(400f, WorldViewDistance.sharedNativeFarPlane(400f, 0))
        assertEquals(WorldViewDistance.distantFarPlane(2048), WorldViewDistance.sharedNativeFarPlane(400f, 2048))
        assertEquals(10_000f, WorldViewDistance.sharedNativeFarPlane(10_000f, 2048))
    }

    @Test
    fun `mixed projection depths can reverse surface order while a shared range preserves it`() {
        fun depth(distance: Double, far: Double) = far / (far - 0.01) * (1.0 - 0.01 / distance)
        val distantFar = WorldViewDistance.distantFarPlane(368).toDouble()
        assertTrue(depth(160.0, distantFar) < depth(128.0, 400.0), "negative control did not reverse order")
        val shared = WorldViewDistance.sharedNativeFarPlane(400f, 2048).toDouble()
        assertTrue(depth(128.0, shared) < depth(160.0, shared))
    }

    @Test
    fun `range negotiation rejects invalid inputs and checked margin overflow`() {
        assertFailsWith<IllegalArgumentException> { WorldViewDistance.sharedNativeFarPlane(Float.NaN, 0) }
        assertFailsWith<IllegalArgumentException> { WorldViewDistance.sharedNativeFarPlane(0f, 0) }
        assertFailsWith<IllegalArgumentException> { WorldViewDistance.sharedNativeFarPlane(1f, -1) }
        assertFailsWith<IllegalArgumentException> { WorldViewDistance.distantFarPlane(0) }
        assertFailsWith<ArithmeticException> { WorldViewDistance.distantFarPlane(Int.MAX_VALUE) }
    }
}
