/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.assets.model.skeletal

import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationRuntimeFactory
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationBackend
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationInspection
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationSnapshot
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalHostStateInput
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayer
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalTrackedDataInput
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SkeletalContentParserRuntimeFactoryTest {
    @Test
    fun `captured factory fails closed after owner registration retires`() {
        var calls = 0
        var closeCalls = 0
        val geometry = object : SkeletalGeometryParser {
            override val format = SkeletalContentFormat.OPTIFINE_CEM
            override val suffixes = setOf(".runtime-factory-test")
            override fun parse(context: SkeletalParseContext, input: InputStream): SkeletalContentDocument =
                error("Parsing is not part of this test.")
        }
        val registration = SkeletalParserRegistration(
            id = "test:runtime-factory-retirement-${System.nanoTime()}",
            geometry = geometry,
            animationRuntimeFactory = object : SkeletalAnimationRuntimeFactory {
                override fun create(
                    identity: SkeletalContentIdentity,
                    animations: Map<String, SkeletalAnimationClip>,
                ): SkeletalAnimationBackend {
                    calls++
                    error("Retired adapter factory must not be called.")
                }

                override fun close() { closeCalls++ }
            },
        )
        val owner = SkeletalContentParsers.register(registration)
        try {
            val captured = requireNotNull(SkeletalContentParsers.animationRuntimeFactory(SkeletalContentFormat.OPTIFINE_CEM))
            owner.close()
            assertEquals(1, closeCalls)
            assertFailsWith<IllegalStateException> {
                captured.create(
                    SkeletalContentIdentity(ResourceLocation("test", "model"), SkeletalContentFormat.OPTIFINE_CEM, "model"),
                    emptyMap(),
                )
            }
            assertEquals(0, calls)
            assertEquals(1, closeCalls)
        } finally {
            owner.close()
        }
    }

    @Test
    fun `retirement rejects a backend created across the close race`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val backend = TestBackend()
        val factoryCloseCalls = java.util.concurrent.atomic.AtomicInteger()
        val geometry = testGeometry()
        val owner = SkeletalContentParsers.register(
            SkeletalParserRegistration(
                id = "test:runtime-factory-race-${System.nanoTime()}",
                geometry = geometry,
                animationRuntimeFactory = object : SkeletalAnimationRuntimeFactory {
                    override fun create(
                        identity: SkeletalContentIdentity,
                        animations: Map<String, SkeletalAnimationClip>,
                    ): SkeletalAnimationBackend {
                        entered.countDown()
                        check(release.await(5, TimeUnit.SECONDS))
                        return backend
                    }

                    override fun close() { factoryCloseCalls.incrementAndGet() }
                },
            ),
        )
        val captured = requireNotNull(SkeletalContentParsers.animationRuntimeFactory(SkeletalContentFormat.OPTIFINE_CEM))
        val create = CompletableFuture.supplyAsync {
            captured.create(SkeletalContentIdentity(ResourceLocation("test", "model"), SkeletalContentFormat.OPTIFINE_CEM, "model"), emptyMap())
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            owner.close()
            assertEquals(0, factoryCloseCalls.get())
            release.countDown()
            assertFailsWith<java.util.concurrent.ExecutionException> { create.get(5, TimeUnit.SECONDS) }
            assertTrue(backend.closed)
            assertTrue(create.isCompletedExceptionally)
            assertEquals(1, factoryCloseCalls.get())
        } finally {
            release.countDown()
            owner.close()
        }
    }

    private fun testGeometry() = object : SkeletalGeometryParser {
        override val format = SkeletalContentFormat.OPTIFINE_CEM
        override val suffixes = setOf(".runtime-factory-test")
        override fun parse(context: SkeletalParseContext, input: InputStream): SkeletalContentDocument = error("Not used.")
    }

    private class TestBackend : SkeletalAnimationBackend {
        var closed = false
        override val active = false
        override val inspection = SkeletalAnimationInspection.EMPTY
        override val trackedDataInputs: List<SkeletalTrackedDataInput> = emptyList()
        override val hostStateInputs: List<SkeletalHostStateInput> = emptyList()
        override var eventConsumer: ((String, SkeletalAnimationEvent) -> Unit)? = null
        override fun resolveTrackedData(reader: (Int) -> Any?) = emptyMap<String, Double>()
        override fun resolveHostState(reader: (SkeletalHostStateInput) -> Double?) = emptyMap<String, Double>()
        override fun updateState(state: SkeletalAnimationState) = Unit
        override fun update(delta: kotlin.time.Duration, state: SkeletalAnimationState) = null
        override fun snapshot(): SkeletalAnimationSnapshot? = null
        override fun restore(snapshot: SkeletalAnimationSnapshot) = false
        override fun renderLayer(name: String, registrationId: Long?): SkeletalRenderLayer? = null
        override fun triggerEvent(event: ResourceLocation) = 0
        override fun dispatchEvents() = Unit
        override fun clearEvents() = Unit
        override fun close() { closed = true }
    }
}
