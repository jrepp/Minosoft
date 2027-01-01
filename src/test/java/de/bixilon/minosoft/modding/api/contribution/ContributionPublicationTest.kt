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

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ContributionPublicationTest {
    private fun ContributionPublication.registry(name: String, capacity: Int = 16) =
        registry(name, String::class.java, String::class.java, capacity)

    @Test
    fun `two registries publish and withdraw together while retained views stay stable`() {
        val publication = ContributionPublication()
        val assets = publication.registry("assets")
        val inventory = publication.registry("inventory")
        val before = publication.view()
        val handles = publication.prepare {
            val first = assets.register("owner", "provider")
            assertNull(assets.get("owner"))
            val second = inventory.register("active", "pack")
            assertNull(inventory.get("active"))
            first to second
        }
        val active = publication.view()
        assertEquals(before.revision + 1, active.revision)
        assertEquals("provider", assets.get("owner", active))
        assertEquals("pack", inventory.get("active", active))
        assertNull(assets.get("owner", before))
        publication.withdraw {
            handles.first.close()
            handles.second.close()
            assertEquals("provider", assets.get("owner"))
            assertEquals("pack", inventory.get("active"))
        }
        assertEquals(active.revision + 1, publication.view().revision)
        assertNull(assets.get("owner"))
        assertNull(inventory.get("active"))
        assertEquals("provider", assets.get("owner", active))
    }

    @Test
    fun `failed candidate preserves old values and stale handles cannot remove replacements`() {
        val publication = ContributionPublication()
        val assets = publication.registry("assets")
        val inventory = publication.registry("inventory")
        val old = assets.register("owner", "old")
        val revision = publication.view().revision
        var failed: AutoCloseable? = null
        assertFailsWith<IllegalArgumentException> {
            publication.prepare {
                old.close()
                failed = assets.register("owner", "rejected")
                inventory.register("active", "rejected")
                throw IllegalArgumentException("late validation")
            }
        }
        failed!!.close()
        assertEquals(revision, publication.view().revision)
        assertEquals("old", assets.get("owner"))
        assertNull(inventory.get("active"))
        val replacement = publication.prepare {
            old.close()
            assets.register("owner", "new")
        }
        old.close()
        assertEquals("new", assets.get("owner"))
        replacement.close()
        assertNull(assets.get("owner"))
    }

    @Test
    fun `caught nested failure cannot publish a partial candidate`() {
        val publication = ContributionPublication()
        val values = publication.registry("values")
        assertFailsWith<IllegalStateException> {
            publication.prepare {
                values.register("first", "candidate")
                assertFailsWith<IllegalArgumentException> {
                    publication.prepare { values.register("second", "candidate"); throw IllegalArgumentException("nested") }
                }
            }
        }
        assertTrue(values.values().isEmpty())
        publication.prepare { values.register("valid", "ok") }.close()
    }

    @Test
    fun `concurrent native publication rejects prepared insertions without losing native state`() {
        val publication = ContributionPublication()
        val candidate = publication.registry("candidate")
        val native = publication.registry("native")
        Executors.newSingleThreadExecutor().use { executor ->
            var nativeHandle: AutoCloseable? = null
            assertFailsWith<IllegalStateException> {
                publication.prepare {
                    candidate.register("candidate", "not published")
                    nativeHandle = executor.submit<AutoCloseable> {
                        assertNull(candidate.get("candidate"))
                        native.register("native", "published")
                    }.get(5, TimeUnit.SECONDS)
                }
            }
            assertNull(candidate.get("candidate"))
            assertEquals("published", native.get("native"))
            nativeHandle!!.close()
        }
    }

    @Test
    fun `withdrawal rebases identity removals without deleting a new owner`() {
        val publication = ContributionPublication()
        val values = publication.registry("values")
        val old = values.register("owner", "old")
        val other = values.register("other", "remove")
        Executors.newSingleThreadExecutor().use { executor ->
            var replacement: AutoCloseable? = null
            publication.withdraw {
                old.close()
                other.close()
                replacement = executor.submit<AutoCloseable> {
                    old.close()
                    values.register("owner", "replacement")
                }.get(5, TimeUnit.SECONDS)
            }
            assertEquals("replacement", values.get("owner"))
            assertNull(values.get("other"))
            replacement!!.close()
        }
    }

    @Test
    fun `withdrawal publishes completed removals while preserving cleanup failure`() {
        val publication = ContributionPublication()
        val values = publication.registry("values")
        val handle = values.register("owner", "active")
        val primary = IllegalArgumentException("resource cleanup")
        assertSame(primary, assertFailsWith<IllegalArgumentException> {
            publication.withdraw { handle.close(); throw primary }
        })
        assertNull(values.get("owner"))
    }

    @Test
    fun `views are owner bound snapshots and collection results cannot be modified`() {
        val publication = ContributionPublication()
        val values = publication.registry("values")
        values.register("owner", "active").use {
            assertFailsWith<IllegalArgumentException> { values.get("owner", ContributionPublication().view()) }
            assertFailsWith<UnsupportedOperationException> { (values.values() as MutableList).clear() }
            assertEquals("active", values.get("owner"))
        }
    }

    @Test
    fun `registry bounds and duplicate rejection leave published state unchanged`() {
        val publication = ContributionPublication()
        assertFailsWith<IllegalArgumentException> { publication.registry("invalid", 4097) }
        val values = publication.registry("values", 1)
        values.register("first", "active").use {
            val revision = publication.view().revision
            assertFailsWith<IllegalStateException> { values.register("first", "duplicate") }
            assertFailsWith<IllegalStateException> { values.register("second", "excess") }
            assertEquals(revision, publication.view().revision)
            assertEquals(listOf("active"), values.values())
        }
    }
}
