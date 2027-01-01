/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.state.render.FragmentBlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile

class ImmersiveEngineeringFragmentDevicesIntegrationTest {
    @Test fun `original blockstates and chunk NBT select seven device fragments in every orientation`() {
        val artifact=System.getenv("MINOSOFT_IE_ARTIFACT")?.let(Path::of) ?: throw SkipException("Set pinned IE artifact")
        val catalogPath=System.getenv("MINOSOFT_IE_STRUCTURE_CATALOG")?.let(Path::of) ?: throw SkipException("Set IE catalog")
        assertEquals(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(artifact)).joinToString("") { "%02x".format(it) },
            "7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795")
        val models=mapOf("sample_drill" to "block/metal_device/core_drill", "blastfurnace_preheater" to "block/metal_device/blastfurnace_preheater",
            "transformer" to "block/connector/transformer_mv_left", "transformer_hv" to "block/connector/transformer_hv_left",
            "current_transformer" to "block/connector/e_meter", "tesla_coil" to "block/metal_device/teslacoil", "circuit_table" to "block/wooden_device/circuit_table")
        val assets=MemoryAssetsManager()
        ZipFile(artifact.toFile()).use { zip ->
            for(entry in zip.entries()) {
                val prefix="assets/immersiveengineering/"
                if(entry.isDirectory || !entry.name.startsWith(prefix) ||
                    !(entry.name.startsWith(prefix+"models/") || entry.name.startsWith(prefix+"blockstates/"))) continue
                assets.push(ResourceLocation.of("immersiveengineering:"+entry.name.removePrefix(prefix)),zip.getInputStream(entry).use { it.readBytes() })
            }
        }
        assets.push(ResourceLocation.of("minecraft:models/block/block.json"),"{}")
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4");session::assets.forceSet(assets.box())
        val gui=GuiRenderTestUtil.create();gui.context::session.forceSet(session)
        val loader=createLoader();loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        val catalog=RemoteRegistryCatalogReader.read(catalogPath)
        ImmersiveEngineeringSplitModels.register("test:ie-device-split").use {
            ImmersiveEngineeringFragmentBlockEntity.register("test:ie-device-entities").use {
                SessionContentBridge.register("test:ie-device-content",catalog.externalContent()) { it === session }.use {
                    GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                    session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                    val position=BlockPosition(0,4,0);val chunk=requireNotNull(session.world.chunks[position.chunkPosition])
                    var states=0;var selections=0
                    for((id,path) in models) {
                        val block=requireNotNull(session.registries.block[ResourceLocation.of("immersiveengineering:$id")])
                        val prototype=requireNotNull(loader.block.loadState(block))
                        gui.context.textures.prepareDummyTextures();prototype.bake(gui.context,block)
                        for(state in block.states) {
                            states++
                            val mirrored=state.properties.any { it.key.name=="mirrored" && it.value.toString()=="true" }
                            val file=path+(if(mirrored) "_mirrored" else "")+"_split"
                            val fragments=requireNotNull(loader.block.loadBlock(ResourceLocation.of("immersiveengineering:$file"))?.fragments)
                            val render=requireNotNull(state.model);assertTrue(render is FragmentBlockRender)
                            session.world[position]=null
                            session.world[position]=state
                            val entity=chunk.applyBlockEntityData(position.inChunkPosition,emptyMap()) as? ImmersiveEngineeringFragmentBlockEntity
                            assertNotNull(entity)
                            val sourceSlave=state.properties.any { it.key.name=="multiblockslave" && it.value.toString()=="true" }
                            val expected=when(id) {
                                "current_transformer" -> ModelFragments.Cell(0,if(sourceSlave) 0 else -1,0)
                                "tesla_coil" -> ModelFragments.Cell(0,0,if(sourceSlave) -1 else 0)
                                "circuit_table" -> ModelFragments.Cell(if(sourceSlave) 1 else 0,0,0)
                                "transformer","transformer_hv" -> ModelFragments.Cell(0,if(sourceSlave) 1 else 0,0)
                                else -> ModelFragments.Cell(0,0,0)
                            }
                            assertEquals(entity!!.modelFragmentCell(),expected)
                            val consumer=Counting();val props=WorldRenderProps(Vec3f.EMPTY,consumer,null,arrayOfNulls(6),ByteArray(7) { -1 },ChunkMeshDetails.ALL,null)
                            fun check() {
                                consumer.count=0;render.render(props,position,state,entity,null)
                                assertEquals(consumer.count,fragments.parts[entity.modelFragmentCell()]?.size ?: 0,"$id ${entity.modelFragmentCell()}");selections++
                            }
                            check()
                            if(id in setOf("sample_drill","blastfurnace_preheater","transformer","transformer_hv")) {
                                for(dummy in 0..2) {
                                    chunk.applyBlockEntityData(position.inChunkPosition,mapOf("dummy" to dummy))
                                    assertEquals(entity.modelFragmentCell(),ModelFragments.Cell(0,dummy,0));check()
                                }
                                expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(mapOf("dummy" to 3)) }
                                assertEquals(entity.modelFragmentCell(),ModelFragments.Cell(0,2,0));check()
                            }
                        }
                    }
                    println("IE_STATIC_DEVICE_FRAGMENTS devices=7 states=$states selections=$selections")
                }
            }
            for(id in models.keys) assertFalse(ContentBlockEntities.contains(ResourceLocation.of("immersiveengineering:$id")))
        }
    }
    private class Counting : BlockVertexConsumer {
        var count=0
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) { count++ }
    }
}
