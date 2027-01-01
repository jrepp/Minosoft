/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.Axes
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.blocks.state.BlockStateFlags
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.variant.SingleVariantBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.render.VariantPartsBlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockShapeResolver
import de.bixilon.minosoft.data.registries.shapes.aabb.AABB
import de.bixilon.minosoft.data.registries.blocks.shapes.collision.context.SimpleCollisionContext
import de.bixilon.minosoft.data.registries.shapes.collision.CollisionShape
import de.bixilon.minosoft.data.world.iterator.WorldIterator
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer

class MekanismCableIntegrationTest {
    @Test fun `original cable OBJ becomes native item and connected terrain geometry for all tiers`() {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact two-module pack"))
        val target=NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4")
        val gui=GuiRenderTestUtil.create();val loader=createLoader()
        loader::context.forceSet(gui.context)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        gui.context::session.forceSet(session);gui.context::models.forceSet(loader)
        val source=target.sources.single { it.artifact.mods.single().id=="mekanism" }
        ZipFile(source.path.toFile()).use { zip ->
            fun text(path: String)=zip.getInputStream(requireNotNull(zip.getEntry("assets/mekanism/"+path))).use { it.readBytes().decodeToString() }
            val names=listOf("block/transmitter/small/small")+MekanismCableGeometry.tiers.map { "block/transmitter/small/universal_cable/$it" }
            val assets=loader.createAssets(names.associate { "mekanism:$it" to text("models/$it.json") }+("minecraft:block/block" to "{}"))
            assets.push(MekanismCableGeometry.asset,text("models/block/transmitter_small.obj.mek"))
            for (tier in MekanismCableGeometry.tiers) assets.push(ResourceLocation.of("mekanism:blockstates/${tier}_universal_cable.json"),text("blockstates/${tier}_universal_cable.json"))
            session::assets.forceSet(assets.box())
            val geometry=MekanismCableGeometry.parse(text("models/block/transmitter_small.obj.mek").encodeToByteArray())
            for (side in 0..5) for (tier in MekanismCableGeometry.tiers) {
                assertEquals((0..3).map { geometry.part(side,it,tier).size },listOf(4,20,20,1))
                assertEquals(geometry.part(side,5,tier).size,1)
            }
            expectThrows(IllegalArgumentException::class.java) { MekanismCableGeometry.parse(ByteArray(65_537)) }
            val original=text("models/block/transmitter_small.obj.mek")
            for (bad in listOf(original.replaceFirst("v 0.312500","v NaN"),original.replaceFirst("usemtl CentreMaterialDown","usemtl Unknown"),original+"\ncall external.obj\n")) {
                expectThrows(IllegalArgumentException::class.java) { MekanismCableGeometry.parse(bad.encodeToByteArray()) }
            }
            MekanismCableModels.register("test:cables").use {
                expectThrows(IllegalArgumentException::class.java) { MekanismCableModels.register("test:cables-duplicate") }
                MekanismTileUpdates.register("test:cable-tiles").use {
                    SessionContentBridge.register("test:cable-content",target.content) { it===session }.use {
                        GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                        session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                        val position=BlockPosition(0,4,0);val chunk=requireNotNull(session.world.chunks[position.chunkPosition])
                        for (tier in MekanismCableGeometry.tiers) {
                            val id=ResourceLocation.of("mekanism:${tier}_universal_cable")
                            val model=de.bixilon.minosoft.gui.rendering.models.item.ItemModel(textures=emptyMap())
                            val item=requireNotNull(de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions.prepare(id,gui.context,model))
                            gui.context.textures.prepareDummyTextures()
                            val itemRender=item.prototype.bake() as de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedModel
                            assertEquals(itemRender.faces.sumOf { it.size },6)
                            assertFalse(item.complete)

                            val block=requireNotNull(session.registries.block[id])
                            val prototype=requireNotNull(loader.block.loadState(block))
                            gui.context.textures.prepareDummyTextures();prototype.bake(gui.context,block)
                            val state=block.states.default;session.world[position]=state
                            val entity=chunk.applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismCableBlockEntity
                            val render=requireNotNull(state.model)
                            fun count(): Int {
                                val texture=gui.context.textures.static.create(ResourceLocation.of("mekanism:textures/block/models/multipart/${tier}_universal_cable.png"))
                                val consumer=CountingConsumer(texture)
                                val props=WorldRenderProps(Vec3f.EMPTY,consumer,null,arrayOfNulls(6),ByteArray(7) { -1 },ChunkMeshDetails.ALL,null)
                                render.render(props,position,state,entity,null)
                                return consumer.count
                            }
                            assertFalse(BlockStateFlags.FULL_COLLISION in state.flags)
                            assertFalse(BlockStateFlags.FULL_OUTLINE in state.flags)
                            fun collision() = requireNotNull(BlockShapeResolver.collision(session,null,position,state,entity))
                            fun outline() = requireNotNull(BlockShapeResolver.outline(session,position,state))
                            val corner=AABB(.01,4.01,.01,.2,4.2,.2)
                            val center=AABB(.4,4.4,.4,.6,4.6,.6)
                            assertFalse(WorldIterator(corner,session.world,chunk).hasCollisions(corner,null,fluids=false))
                            assertTrue(WorldIterator(center,session.world,chunk).hasCollisions(center,null,fluids=false))
                            val above=AABB(.4,4.75,.4,.6,5.0,.6)
                            val falling=CollisionShape(session.world,SimpleCollisionContext(above),above,Vec3d(0.0,-.5,0.0),chunk)
                            try { assertEquals(falling.calculateMaxDistance(above,Vec3d(0.0),-.5,de.bixilon.minosoft.data.Axes.Y),-.0625) }
                            finally { falling.free() }
                            val clear=CollisionShape(session.world,SimpleCollisionContext(corner),corner,Vec3d(0.0,-.1,0.0),chunk)
                            try { assertEquals(clear.calculateMaxDistance(corner,Vec3d(0.0),-.1,de.bixilon.minosoft.data.Axes.Y),-.1) }
                            finally { clear.free() }
                            val origin=Vec3d(.5,.5,-1.0);val forward=Vec3d(0.0,0.0,1.0)
                            assertEquals(outline().raycast(origin,forward)?.distance,1.3125)
                            assertEquals(collision().raycast(origin,forward)?.distance,1.3125)
                            assertEquals(count(),6)
                            entity.updateNBT(mapOf("connections" to 12))
                            assertEquals(entity.modes(),intArrayOf(3,3,0,0,3,3));assertEquals(count(),12)
                            assertEquals(outline().raycast(origin,forward)?.distance,1.0)
                            assertEquals(collision().raycast(origin,forward)?.distance,1.0)
                            for (mode in 0..3) {
                                entity.updateNBT(mapOf("connections" to 0,"acceptors" to 1,"connection" to intArrayOf(mode)))
                                assertEquals(count(),listOf(9,25,25,6)[mode])
                            }
                            val accepted=entity.blockShapes
                            expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(mapOf("connections" to 64)) }
                            assertSame(entity.blockShapes,accepted)
                            val update=OutByteBuffer().apply {
                                writeLong(4L);writeByte(10);writeByte(1);writeShort(11);writeBareByteArray("connections".encodeToByteArray());writeByte(48);writeByte(0)
                            }.toArray()
                            assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,update))
                            assertEquals(entity.modes(),intArrayOf(3,3,3,3,0,0));assertEquals(count(),12)
                        }
                    }
                }
            }
            for (tier in MekanismCableGeometry.tiers) assertFalse(ContentBlockEntities.contains(ResourceLocation.of("mekanism:${tier}_universal_cable")))
        }
    }
    private class CountingConsumer(private val led: ShaderTexture) : BlockVertexConsumer {
        var count = 0
        val lit = mutableListOf<Vec3f>()
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            count++
            if (texture === led && (0..3).all { uv[it].u < 0.1f }) {
                for (vertex in 0..3) lit += Vec3f(positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
            }
        }
    }
}
