/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ModRegistrationScopeTest {
    @Test
    fun `reused cleanup failure cannot interrupt independent retirement`() {
        val scope = ModRegistrationScope()
        val shared = IllegalStateException("shared failure")
        val closed = mutableListOf<Int>()
        scope.own(AutoCloseable { closed += 1 })
        scope.own(AutoCloseable { closed += 2; throw shared })
        scope.own(AutoCloseable { closed += 3; throw shared })
        assertSame(shared, assertFailsWith<IllegalStateException> { scope.close() })
        assertEquals(listOf(3, 2, 1), closed)
        scope.close()
        assertEquals(listOf(3, 2, 1), closed)
    }

    @Test
    fun `cleanup is reversed idempotent and preserves independent failures`() {
        val scope = ModRegistrationScope()
        val closed = mutableListOf<Int>()
        scope.own(AutoCloseable { closed += 1; error("first") })
        scope.own(AutoCloseable { closed += 2; error("second") })
        val failure = assertFailsWith<IllegalStateException> { scope.close() }
        assertEquals(listOf(2, 1), closed)
        assertEquals("second", failure.message)
        assertEquals("first", failure.suppressed.single().message)
        scope.close()
        assertEquals(listOf(2, 1), closed)
    }

    @Test
    fun `rejected late registrations are closed and can reenter cleanup`() {
        val scope = ModRegistrationScope()
        scope.own(AutoCloseable { scope.close() })
        scope.close()
        var closed = false
        assertFailsWith<IllegalStateException> { scope.own(AutoCloseable { closed = true }) }
        assertTrue(closed)
    }
}
