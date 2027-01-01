/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.minosoft.gui.rendering.chunk.queue.meshing.ChunkMeshingQueue
import de.bixilon.minosoft.gui.rendering.chunk.queue.meshing.MeshQueueItem
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.minosoft.data.registries.blocks.state.TestBlockStates
import de.bixilon.minosoft.data.world.chunk.chunk.ChunkData
import de.bixilon.minosoft.data.world.chunk.heightmap.FixedHeightmap
import de.bixilon.minosoft.data.world.positions.ChunkPosition
import de.bixilon.minosoft.data.world.positions.SectionPosition
import de.bixilon.minosoft.gui.rendering.camera.occlusion.SectionPositionSet
import de.bixilon.minosoft.gui.rendering.camera.occlusion.WorldOcclusionManager
import de.bixilon.minosoft.gui.rendering.terrain.runtime.TerrainBuildCause
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

class SurfaceDependencySchedulingIntegrationTest {
    @Test
    fun `visible elevated platform schedules hidden surface dependencies without unrelated underground sections`() {
        verify(visiblePlatform = true, expectedHeights = setOf(3, 6))
    }

    @Test
    fun `fully hidden column does not schedule surface dependencies`() {
        verify(visiblePlatform = false, expectedHeights = emptySet())
    }

    @Test
    fun `already queued visible platform still releases its hidden surface dependencies`() {
        verify(visiblePlatform = true, expectedHeights = setOf(3, 6), platformAlreadyQueued = true)
    }

    @Test
    fun `stationary visibility loop wakes newly deferred whole columns`() {
        verify(visiblePlatform = true, expectedHeights = setOf(3, 6), automatic = true)
    }

    @Test
    fun `stationary visibility loop wakes newly deferred surface replacements`() {
        verify(visiblePlatform = true, expectedHeights = setOf(3, 6), platformAlreadyQueued = true, automatic = true)
    }

    @Test
    fun `new deferred work does not force a fully hidden column to build`() {
        verify(visiblePlatform = false, expectedHeights = emptySet(), automatic = true)
    }

    private fun verify(visiblePlatform: Boolean, expectedHeights: Set<Int>, platformAlreadyQueued: Boolean = false, automatic: Boolean = false) {
        val renderer = ChunkRendererTest().create()
        try {
            val position = ChunkPosition(2, 2)
            val chunk = renderer.world.chunks.update(position, ChunkData(), true)
            for (height in listOf(2, 3, 6)) {
                requireNotNull(chunk.sections.create(height)).blocks[1, 2, 3] = TestBlockStates.MODEL1
            }
            chunk.light::heightmap.forceSet(FixedHeightmap(64))
            val visible = SectionPositionSet(ChunkPosition(0, 0), 10, -4, 20)
            if (visiblePlatform) visible += SectionPosition(2, 6, 2)
            WorldOcclusionManager::class.java.getFieldOrNull("graph")!!.field[renderer.context.camera.occlusion] = visible

            if (platformAlreadyQueued) {
                renderer.meshingQueue.add(requireNotNull(chunk[6]), TerrainBuildCause.UNKNOWN)
                renderer.culledQueue += requireNotNull(chunk[2])
                renderer.culledQueue += requireNotNull(chunk[3])
            } else {
                renderer.culledQueue += chunk
            }
            if (automatic) renderer.visibility.update() else renderer.culledQueue.enqueue()

            val queue = ChunkMeshingQueue::class.java.getFieldOrNull("queue")!!.field
                .get<List<MeshQueueItem>>(renderer.meshingQueue)
            assertEquals(queue.map { it.section.height }.toSet(), expectedHeights)
            assertEquals(renderer.meshingQueue.size, expectedHeights.size)
            renderer.culledQueue.enqueue()
            assertEquals(renderer.meshingQueue.size, expectedHeights.size)
        } finally {
            renderer.meshingQueue.clear()
            renderer.terrain.close()
            renderer.context.shaderPipeline.close()
        }
    }
}
