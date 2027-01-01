/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.network.session.play.channel

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConfigurationPayloadRegistryTest {
    private val channel = ResourceLocation.of("test:configuration")

    @Test
    fun `handlers share neutral dispatch with ordered consumption and detached payloads`() {
        val registry = ConfigurationPayloadRegistry<String>()
        val calls = mutableListOf<String>()
        registry.register("test:first") { context, received, bytes ->
            assertEquals(channel, received)
            calls += context
            bytes[0] = 9
            false
        }.use {
            registry.register("test:second") { _, _, bytes ->
                assertEquals(1, bytes[0])
                calls += "consumed"
                true
            }.use {
                registry.register("test:third") { _, _, _ -> error("Consumed packets must stop dispatch.") }.use {
                    val bytes = byteArrayOf(1)
                    assertTrue(registry.handle("configuration", channel, bytes))
                    assertEquals(1, bytes[0])
                    assertEquals(listOf("configuration", "consumed"), calls)
                }
            }
        }
        assertTrue(registry.owners().isEmpty())
        assertFalse(registry.handle("configuration", channel, byteArrayOf(1)))
    }

    @Test
    fun `duplicate owners failure propagation payload bounds and stale handles are explicit`() {
        val registry = ConfigurationPayloadRegistry<Unit>()
        val old = registry.register("test:owner") { _, _, _ -> true }
        assertFailsWith<IllegalArgumentException> { registry.register("test:owner") { _, _, _ -> false } }
        assertTrue(registry.handle(Unit, channel, byteArrayOf()))
        old.close()
        registry.register("test:owner") { _, _, _ -> throw IllegalArgumentException("bad handshake") }.use {
            old.close()
            assertFailsWith<IllegalArgumentException> { registry.handle(Unit, channel, byteArrayOf()) }
            assertEquals(listOf("test:owner"), registry.owners())
        }
        assertFailsWith<IllegalArgumentException> { registry.handle(Unit, channel, ByteArray(ConfigurationPayloadRegistry.MAX_PAYLOAD_BYTES + 1)) }
    }

    @Test
    fun `closing a handler waits for inflight work and prevents later callbacks`() {
        val registry = ConfigurationPayloadRegistry<Unit>()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val closing = CountDownLatch(1)
        val registration = registry.register("test:owner") { _, _, _ ->
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            true
        }
        Executors.newFixedThreadPool(2).use { executor ->
            val handling = executor.submit<Boolean> { registry.handle(Unit, channel, byteArrayOf()) }
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                val closed = executor.submit {
                    closing.countDown()
                    registration.close()
                }
                assertTrue(closing.await(5, TimeUnit.SECONDS))
                assertFalse(closed.isDone)
                release.countDown()
                assertTrue(handling.get(5, TimeUnit.SECONDS))
                closed.get(5, TimeUnit.SECONDS)
                assertFalse(registry.handle(Unit, channel, byteArrayOf()))
            } finally {
                release.countDown()
                registration.close()
            }
        }
    }
}
