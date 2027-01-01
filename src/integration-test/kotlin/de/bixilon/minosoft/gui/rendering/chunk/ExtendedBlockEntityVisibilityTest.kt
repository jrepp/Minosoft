/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.chunk

import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.state.TestBlockStates
import de.bixilon.minosoft.data.world.chunk.chunk.Chunk
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.data.world.positions.ChunkPosition
import de.bixilon.minosoft.data.world.positions.InSectionPosition
import de.bixilon.minosoft.data.world.positions.SectionPosition
import de.bixilon.minosoft.gui.rendering.camera.frustum.Frustum
import de.bixilon.minosoft.gui.rendering.camera.frustum.FrustumResults
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderBounds
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMeshes
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.chunk.mesh.types.ChunkMeshTypeMap
import de.bixilon.minosoft.gui.rendering.terrain.runtime.TerrainDirectionalVisibility
import org.testng.Assert.*
import org.testng.annotations.Test

class ExtendedBlockEntityVisibilityTest {
    @Test fun `upper model remains visible outside base terrain without duplicate submissions and retires with owner section`() {
        val renderer=ChunkRendererTest().create()
        val frustum=object : Frustum {
            override fun containsSphere(x:Float,y:Float,z:Float,radius:Float)=FrustumResults.PARTLY_INSIDE
            override fun containsAABB(minX:Float,minY:Float,minZ:Float,maxX:Float,maxY:Float,maxZ:Float)=
                if(maxY>112f) FrustumResults.PARTLY_INSIDE else FrustumResults.OUTSIDE
            override fun containsAABB(minX:Float,minY:Float,minZ:Float,maxX:Float,maxY:Float,maxZ:Float,full:Boolean)=containsAABB(minX,minY,minZ,maxX,maxY,maxZ)
        }
        renderer.context.camera.frustum.javaClass.getDeclaredField("frustum").apply { isAccessible=true }.set(renderer.context.camera.frustum,frustum)
        val entity=object : BlockEntity(renderer.session,BlockPosition(0,110,0),TestBlockStates.MODEL1) { }
        val model=object : BlockEntityRenderer {
            override val entity=entity
            override val extendedBounds=BlockEntityRenderBounds(-2.0,0.0,-2.0,3.0,7.0,3.0)
            override fun draw()=Unit
            override fun load()=Unit
            override fun unload()=Unit
            override fun drop()=Unit
        }
        val section=requireNotNull(Chunk(renderer.world,ChunkPosition(0,0)).getOrPut(6))
        val position=SectionPosition(0,6,0)
        val mesh=ChunkMeshes(section,position,InSectionPosition(0,14,0),InSectionPosition(1,15,1),
            ChunkMeshDetails.ALL,null,0,TerrainDirectionalVisibility.ALL,0,ChunkMeshTypeMap(),listOf(InSectionPosition(0,14,0)),arrayOf(model))
        renderer.loaded+=mesh
        assertEquals(renderer.visibility.meshes.entities,listOf(model),"Incremental insertion must retain the upper model")
        val snapshot=renderer.loaded.visibilitySnapshot()
        assertTrue(snapshot.candidates.isEmpty(),"Base terrain must remain outside the controlled frustum")
        assertEquals(snapshot.independentEntities,listOf(model))
        renderer.visibility.meshes.addIndependent(snapshot.independentEntities)
        assertEquals(renderer.visibility.meshes.entities,listOf(model),"Visible and independent routes must not duplicate the same owner")
        renderer.loaded-=position
        assertTrue(renderer.visibility.meshes.entities.isEmpty())
        assertTrue(renderer.loaded.visibilitySnapshot().independentEntities.isEmpty())
    }
}
