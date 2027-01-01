/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.ContentDefinition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.concurrent.*

class ContentPlacementRulesIntegrationTest {
    private fun fixture(run: (PlaySession,ContentBlock,ContentBlockItem,BlockTarget,ItemStack) -> Unit) {
        IT.VERSION
        val session = createSession(worldSize=1,version="1.20.4")
        val id = ResourceLocation.of("test:placement")
        val block = ContentBlock(id,session,ContentDefinition(id.toString(),true,true,blockProperties=mapOf("facing" to listOf("north","east"))))
        val item = ContentBlockItem(id,block)
        val stone = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
        val target = BlockTarget(Vec3d(.5,5.0,.5),2.0,Directions.UP,stone,null,de.bixilon.minosoft.data.world.positions.BlockPosition(0,4,0))
        run(session,block,item,target,ItemStack(item))
    }

    @Test
    fun `rules validate native state membership and reject duplicates without losing the accepted owner`() = fixture { session,block,item,target,stack ->
        val id = block.identifier
        val east = block.state(mapOf("facing" to "east"))
        assertSame(item.getPlacementState(session,target,stack),block.states.default)
        ContentPlacementRules.register("test:owner",id) { context ->
            assertEquals(context.position,target.blockPosition+Directions.UP)
            east
        }.use {
            expectThrows(IllegalArgumentException::class.java) { ContentPlacementRules.register("test:other",id) { null } }
            assertSame(item.getPlacementState(session,target,stack),east)
        }
        ContentPlacementRules.register("test:owner",id) { null }.use {
            assertSame(item.getPlacementState(session,target,stack),block.states.default)
        }
        val fern = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:fern")]).states.default
        session.world[target.blockPosition] = fern
        val replacing = BlockTarget(Vec3d(.5,4.5,.5),2.0,Directions.UP,fern,null,target.blockPosition)
        ContentPlacementRules.register("test:owner",id) { context ->
            assertEquals(context.position,target.blockPosition)
            east
        }.use {
            assertSame(item.getPlacementState(session,replacing,stack),east)
            assertSame(session.world[target.blockPosition],fern)
        }
        val foreign = ContentBlock(ResourceLocation.of("test:foreign"),session,ContentDefinition("test:foreign",true,false))
        for (bad in listOf(foreign.states.default,BlockState(block,block.states.default.properties,block.flags))) {
            ContentPlacementRules.register("test:owner",id) { bad }.use {
                expectThrows(IllegalArgumentException::class.java) { item.getPlacementState(session,target,stack) }
                assertNull(session.world[target.blockPosition+Directions.UP]); assertEquals(stack.count,1)
            }
        }
        assertFalse(ContentPlacementRules.contains(id))
    }

    @Test
    fun `close waits for in flight callback and stale handles cannot remove equal replacements`() = fixture { session,block,item,target,stack ->
        val started = CountDownLatch(1); val release = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val east = block.state(mapOf("facing" to "east"))
        val rule: (ContentPlacementContext) -> BlockState? = {
            started.countDown(); check(release.await(3,TimeUnit.SECONDS)); east
        }
        val stale = ContentPlacementRules.register("test:owner",block.identifier,rule)
        try {
            val worker = pool.submit(Callable { item.getPlacementState(session,target,stack) })
            assertTrue(started.await(3,TimeUnit.SECONDS))
            val close = pool.submit { stale.close() }
            expectThrows(TimeoutException::class.java) { close.get(50,TimeUnit.MILLISECONDS) }
            release.countDown()
            assertSame(worker.get(3,TimeUnit.SECONDS),east); close.get(3,TimeUnit.SECONDS)
            assertFalse(ContentPlacementRules.contains(block.identifier))
            ContentPlacementRules.register("test:owner",block.identifier,rule).use {
                stale.close()
                assertTrue(ContentPlacementRules.contains(block.identifier))
                assertSame(item.getPlacementState(session,target,stack),east)
            }
        } finally {
            release.countDown(); stale.close(); pool.shutdownNow()
        }
    }
}
