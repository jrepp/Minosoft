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

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class PublishedCallbacksTest {
    @Test
    fun `distinct callback signatures publish once with no erased result casts`() {
        val publication = ContributionPublication()
        val text = PublishedCallbacks<String,(String)->String>("text",String::class.java,2,publication)
        val numbers = PublishedCallbacks<String,(Int)->Int>("numbers",String::class.java,2,publication)
        val before = publication.view()
        val leases = publication.prepare {
            val result = listOf(text.register("one") { it + "!" },numbers.register("one") { it + 1 })
            assertTrue(text.keys().isEmpty());assertTrue(numbers.keys().isEmpty())
            result
        }
        val active = publication.view()
        assertEquals(before.revision + 1,active.revision)
        assertTrue(text.snapshot(before).isEmpty())
        assertEquals("yes!",text.snapshot(active).single().invoke { it("yes") })
        assertEquals(42,numbers.snapshot(active).single().invoke { it(41) })
        val retained = text.snapshot(active).single()
        publication.withdraw {
            leases.asReversed().forEach(AutoCloseable::close)
            assertEquals("still!",retained.invoke { it("still") })
            assertEquals(listOf("one"),text.keys())
        }
        assertTrue(text.keys().isEmpty());assertTrue(numbers.keys().isEmpty())
        assertNull(retained.invoke { it("retired") })
        assertEquals(listOf("one"),text.keys(active))
    }

    @Test
    fun `rejected entries and preparations retire exactly their introduced callbacks`() {
        val publication = ContributionPublication()
        val callbacks = PublishedCallbacks<String,()->Int>("limited",String::class.java,1,publication)
        val discarded = AtomicInteger()
        val first = callbacks.register("one",{ 1 })
        assertFailsWith<IllegalArgumentException> { callbacks.register("one",{ 2 }) { discarded.incrementAndGet() } }
        assertFailsWith<IllegalArgumentException> { callbacks.register("two",{ 2 }) { discarded.incrementAndGet() } }
        val failure = IllegalStateException("candidate failed")
        assertSame(failure,assertFailsWith<IllegalStateException> {
            publication.prepare {
                first.close()
                callbacks.register("two",{ 2 }) { discarded.incrementAndGet() }
                throw failure
            }
        })
        assertEquals(3,discarded.get())
        assertEquals(1,callbacks.snapshot().single().invoke { it() })
        first.close()
        callbacks.register("one",{ 3 }).use {
            first.close()
            assertEquals(3,callbacks.snapshot().single().invoke { it() })
        }
    }

    @Test
    fun `concurrent retirement withdraws metadata and waits for the existing invocation`() {
        val publication = ContributionPublication()
        val callbacks = PublishedCallbacks<String,()->Int>("waiting",String::class.java,1,publication)
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val retired = AtomicInteger()
        val lease = callbacks.register("one",{ entered.countDown(); check(release.await(5,TimeUnit.SECONDS)); 7 }) { retired.incrementAndGet() }
        val handle = callbacks.snapshot().single()
        Executors.newFixedThreadPool(2).use { executor ->
            val running = executor.submit<Int?> { handle.invoke { it() } }
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val closing = executor.submit { lease.close() }
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (callbacks.keys().isNotEmpty() && System.nanoTime() < deadline) Thread.yield()
                assertTrue(callbacks.keys().isEmpty())
                assertFalse(closing.isDone)
                assertEquals(0,retired.get())
                release.countDown()
                assertEquals(7,running.get(5,TimeUnit.SECONDS))
                closing.get(5,TimeUnit.SECONDS)
                assertEquals(1,retired.get())
                assertNull(handle.invoke { it() })
            } finally { release.countDown();lease.close() }
        }
    }

    @Test
    fun `callback can remove itself without running again and foreign views reject`() {
        val publication = ContributionPublication()
        val callbacks = PublishedCallbacks<String,()->Int>("reentrant",String::class.java,1,publication)
        lateinit var lease: AutoCloseable
        lease = callbacks.register("one",{ lease.close();9 })
        val retained = callbacks.snapshot().single()
        assertEquals(9,retained.invoke { it() })
        assertNull(retained.invoke { it() })
        assertFailsWith<IllegalArgumentException> { callbacks.snapshot(ContributionPublication().view()) }
    }

    @Test
    fun `discard cleanup failure preserves the primary and removes execution eligibility`() {
        val publication = ContributionPublication()
        val callbacks = PublishedCallbacks<String,()->Int>("failure",String::class.java,1,publication)
        val primary = IllegalStateException("candidate")
        val cleanup = IllegalArgumentException("cleanup")
        assertSame(primary,assertFailsWith<IllegalStateException> {
            publication.prepare {
                callbacks.register("one",{ 1 }) { throw cleanup }
                throw primary
            }
        })
        assertTrue(primary.suppressed.contains(cleanup))
        assertTrue(ContributionPublication.cleanupIncomplete(primary))
        assertTrue(callbacks.snapshot().isEmpty())
    }
}
