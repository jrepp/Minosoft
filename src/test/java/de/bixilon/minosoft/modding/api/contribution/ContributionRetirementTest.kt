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

package de.bixilon.minosoft.modding.api.contribution

import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.lifecycle.ModActivationSlot
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ContributionRetirementTest {
    private fun ContributionPublication.registry() = registry("callbacks", String::class.java, String::class.java, 8)

    @Test
    fun `scope preserves dependency order after publication instead of closing dependencies early`() {
        val publication = ContributionPublication()
        val values = publication.registry()
        val scope = ModRegistrationScope()
        val order = mutableListOf<String>()
        scope.own(AutoCloseable { order += "dependency" })
        scope.own(values.register("owner", "active") {
            assertNull(values.get("owner"))
            assertTrue(order.isEmpty())
            order += "callback"
        })
        publication.withdraw {
            scope.close()
            assertTrue(order.isEmpty())
            assertEquals("active", values.get("owner"))
        }
        assertEquals(listOf("callback", "dependency"), order)
    }

    @Test
    fun `nested activation owners remain retiring until deferred resource cleanup finishes`() {
        val child = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
        val parent = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val owned = parent.activate { scope ->
            scope.own(child.activate { nested ->
                nested.own(AutoCloseable { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)) })
            })
        }
        Executors.newSingleThreadExecutor().use { executor ->
            val closing = executor.submit { owned.close() }
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS))
                assertTrue(assertFailsWith<IllegalStateException> { child.activate {} }.message!!.contains("RETIRING"))
                assertTrue(assertFailsWith<IllegalStateException> { parent.activate {} }.message!!.contains("RETIRING"))
            } finally { release.countDown() }
            closing.get(10, TimeUnit.SECONDS)
        }
        child.activate {}.close()
        parent.activate {}.close()
    }

    @Test
    fun `deferred nested cleanup failure poisons both child and parent owners`() {
        val child = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
        val parent = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
        val primary = IllegalArgumentException("nested deferred cleanup")
        val owned = parent.activate { scope ->
            scope.own(child.activate { nested -> nested.own(AutoCloseable { throw primary }) })
        }
        assertSame(primary, assertFailsWith<IllegalArgumentException> { owned.close() })
        assertTrue(assertFailsWith<IllegalStateException> { child.activate {} }.message!!.contains("FAILED"))
        assertTrue(assertFailsWith<IllegalStateException> { parent.activate {} }.message!!.contains("FAILED"))
    }

    @Test
    fun `old callback is not retired by a rejected removal candidate`() {
        val publication = ContributionPublication()
        val values = publication.registry()
        var retired = 0
        val old = values.register("owner", "old") { retired++ }
        assertFailsWith<IllegalArgumentException> {
            publication.prepare { old.close(); assertEquals(0, retired); throw IllegalArgumentException("reject") }
        }
        assertEquals("old", values.get("owner"))
        assertEquals(0, retired)
        publication.withdraw { old.close(); assertEquals(0, retired) }
        assertNull(values.get("owner"))
        assertEquals(1, retired)
        old.close()
        assertEquals(1, retired)
    }

    @Test
    fun `discard closes introduced callbacks in reverse order and preserves primary error`() {
        val publication = ContributionPublication()
        val values = publication.registry()
        val order = mutableListOf<Int>()
        val primary = IllegalArgumentException("candidate")
        assertSame(primary, assertFailsWith<IllegalArgumentException> {
            publication.prepare {
                values.register("one", "new") { order += 1; error("retire one") }
                values.register("two", "new") { order += 2; error("retire two") }
                throw primary
            }
        })
        assertEquals(listOf(2, 1), order)
        assertTrue(values.values().isEmpty())
        assertTrue(primary.suppressed.any { it.message == "retire two" })
        assertTrue(primary.suppressed.any { it.message == "retire one" })
    }

    @Test
    fun `retirement is after publication and concurrent closers wait for in flight calls`() {
        val publication = ContributionPublication()
        val values = publication.registry()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val callback = QuiescentCallback<() -> Unit> { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)) }
        val registration = values.register("owner", "active") {
            assertNull(values.get("owner"))
            retired.countDown()
            callback.close()
        }
        Executors.newFixedThreadPool(3).use { executor ->
            val invocation = executor.submit { callback.invoke { it() } }
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            val first = executor.submit { publication.withdraw { registration.close() } }
            assertTrue(retired.await(10, TimeUnit.SECONDS))
            val closing = CountDownLatch(1)
            val second = executor.submit { closing.countDown(); registration.close() }
            try {
                assertTrue(closing.await(10, TimeUnit.SECONDS))
                assertFalse(first.isDone)
                assertFalse(second.isDone)
            } finally { release.countDown() }
            invocation.get(10, TimeUnit.SECONDS)
            first.get(10, TimeUnit.SECONDS)
            second.get(10, TimeUnit.SECONDS)
            assertNull(callback.invoke { it() })
        }
    }

    @Test
    fun `retirement may close its own handle without recursion or duplicate execution`() {
        val publication = ContributionPublication()
        val values = publication.registry()
        val count = AtomicInteger()
        lateinit var handle: AutoCloseable
        handle = values.register("owner", "active") { count.incrementAndGet(); handle.close() }
        handle.close()
        handle.close()
        assertEquals(1, count.get())
    }

    @Test
    fun `discard cleanup failure prevents the activation owner from retrying`() {
        val values = ContributionPublication.shared.registry("failed-callback-discard", String::class.java, String::class.java, 8)
        val slot = ModActivationSlot<ModRegistrationScope, Unit>(::ModRegistrationScope)
        val primary = IllegalArgumentException("candidate")
        assertSame(primary, assertFailsWith<IllegalArgumentException> {
            slot.activate { values.register("owner", "candidate") { error("retirement") }; throw primary }
        })
        assertNull(values.get("owner"))
        assertTrue(assertFailsWith<IllegalStateException> { slot.activate {} }.message!!.contains("FAILED"))
    }

    @Test
    fun `caught rejected registration cleanup failure still rejects the surrounding candidate`() {
        val publication = ContributionPublication()
        val values = publication.registry()
        values.register("owner", "old").use {
            assertFailsWith<IllegalStateException> {
                publication.prepare {
                    assertFailsWith<IllegalStateException> { values.register("owner", "rejected") { error("failed rejected cleanup") } }
                    values.register("second", "must not publish")
                }
            }
            assertEquals("old", values.get("owner"))
            assertNull(values.get("second"))
        }
    }
}
