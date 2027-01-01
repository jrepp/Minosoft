/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.modding.runtime.lifecycle

import de.bixilon.minosoft.modding.api.ModRegistrationScope
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ModActivationSlotTest {
    @Test
    fun `reused acquisition and cleanup failure preserves primary and terminal state`() {
        val slot = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val primary = IllegalArgumentException("shared acquisition and cleanup failure")
        val failure = assertFailsWith<IllegalArgumentException> {
            slot.activate { scope -> scope.own(AutoCloseable { throw primary }); throw primary }
        }
        assertSame(primary, failure)
        assertTrue(assertFailsWith<IllegalStateException> { slot.activate { "unsafe" } }.message!!.contains("FAILED"))
    }

    @Test
    fun `stale and repeated leases cannot close a later activation`() {
        val slot = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val retired = mutableListOf<String>()
        val first = slot.activate { it.own(AutoCloseable { retired += "first" }); "first" }
        first.close()
        val second = slot.activate { it.own(AutoCloseable { retired += "second" }); "second" }
        first.close()
        assertSame(second, slot.current())
        assertEquals(listOf("first"), retired)
        second.close()
        second.close()
        assertNull(slot.current())
        assertEquals(listOf("first", "second"), retired)
    }

    @Test
    fun `acquisition failure rolls back in reverse and permits a fresh activation`() {
        val slot = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val retired = mutableListOf<Int>()
        assertFailsWith<IllegalArgumentException> {
            slot.activate { scope ->
                scope.own(AutoCloseable { retired += 1 })
                scope.own(AutoCloseable { retired += 2 })
                assertNull(slot.current())
                throw IllegalArgumentException("candidate failed")
            }
        }
        assertNull(slot.current())
        assertEquals(listOf(2, 1), retired)
        slot.activate { "valid" }.use { assertEquals("valid", it.value) }
    }

    @Test
    fun `failed rollback attempts every resource and blocks further acquisition`() {
        val slot = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val retired = mutableListOf<Int>()
        val failure = assertFailsWith<IllegalArgumentException> {
            slot.activate { scope ->
                scope.own(AutoCloseable { retired += 1; error("cleanup one") })
                scope.own(AutoCloseable { retired += 2; error("cleanup two") })
                throw IllegalArgumentException("candidate failed")
            }
        }
        assertEquals("candidate failed", failure.message)
        assertEquals(listOf(2, 1), retired)
        val cleanup = failure.suppressed.single { it.message == "cleanup two" }
        assertEquals("cleanup one", cleanup.suppressed.single().message)
        assertTrue(assertFailsWith<IllegalStateException> { slot.activate { "unsafe" } }.message!!.contains("FAILED"))
    }

    @Test
    fun `nested acquisition cleanup failure also prevents changing the outer source`() {
        val inner = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val outer = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val primary = IllegalArgumentException("source acquisition failed")
        val failure = assertFailsWith<IllegalArgumentException> {
            outer.activate {
                inner.activate { scope ->
                    scope.own(AutoCloseable { error("source cleanup failed") })
                    throw primary
                }
                "unreachable"
            }
        }
        assertSame(primary, failure)
        assertTrue(assertFailsWith<IllegalStateException> { outer.activate { "different source" } }.message!!.contains("FAILED"))
        assertTrue(assertFailsWith<IllegalStateException> { inner.activate { "same source" } }.message!!.contains("FAILED"))
    }

    @Test
    fun `retirement failure is terminal and repeated close does not repeat callbacks`() {
        val slot = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        var retired = 0
        val lease = slot.activate { scope -> scope.own(AutoCloseable { retired++; error("cleanup") }); "active" }
        assertFailsWith<IllegalStateException> { lease.close() }
        lease.close()
        assertEquals(1, retired)
        assertNull(slot.current())
        assertTrue(assertFailsWith<IllegalStateException> { slot.activate { "unsafe" } }.message!!.contains("FAILED"))
    }

    @Test
    fun `scope construction failure releases reservation`() {
        var fail = true
        val slot = ModActivationSlot<ModRegistrationScope, String>({
            if (fail) error("scope constructor")
            ModRegistrationScope()
        })
        assertFailsWith<IllegalStateException> { slot.activate { "unused" } }
        fail = false
        slot.activate { "valid" }.close()
    }

    @Test
    fun `activation callbacks run outside lock and overlapping operations reject`() {
        val slot = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        Executors.newFixedThreadPool(2).use { executor ->
            val pending = executor.submit<ModActivationSlot<ModRegistrationScope, String>.Activation> {
                slot.activate { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)); "valid" }
            }
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS))
                assertNull(executor.submit<Any?> { slot.current() }.get(5, TimeUnit.SECONDS))
                assertFailsWith<IllegalStateException> { slot.activate { error("must not acquire") } }
                assertFailsWith<IllegalStateException> { slot.closeCurrent() }
            } finally { release.countDown() }
            pending.get(10, TimeUnit.SECONDS).close()
        }
    }

    @Test
    fun `retirement callbacks run outside lock and prevent early replacement`() {
        val slot = ModActivationSlot<ModRegistrationScope, String>(::ModRegistrationScope)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val lease = slot.activate { scope ->
            scope.own(AutoCloseable { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)) })
            "old"
        }
        Executors.newFixedThreadPool(2).use { executor ->
            val pending = executor.submit { lease.close() }
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS))
                assertNull(executor.submit<Any?> { slot.current() }.get(5, TimeUnit.SECONDS))
                lease.close()
                assertFailsWith<IllegalStateException> { slot.activate { "too early" } }
            } finally { release.countDown() }
            pending.get(10, TimeUnit.SECONDS)
        }
        slot.activate { "next" }.close()
    }
}
