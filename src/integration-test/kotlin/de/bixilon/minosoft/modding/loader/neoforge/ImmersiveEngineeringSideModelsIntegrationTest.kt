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
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedModel
import de.bixilon.minosoft.gui.rendering.models.block.state.render.VariantPartsBlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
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
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile

class ImmersiveEngineeringSideModelsIntegrationTest {
    @Test fun `all eight pinned configurable models bake and replicated capacitor sides select native textures`() {
        val path=System.getenv("MINOSOFT_IE_ARTIFACT")?.let(Path::of) ?: throw SkipException("Set pinned IE artifact")
        val catalogPath=System.getenv("MINOSOFT_IE_STRUCTURE_CATALOG")?.let(Path::of) ?: throw SkipException("Set IE catalog")
        assertEquals(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).joinToString("") { "%02x".format(it) },
            "7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795")
        val assets=MemoryAssetsManager();val names=mutableListOf<ResourceLocation>();val texturePaths=hashSetOf<String>()
        ZipFile(path.toFile()).use { zip ->
            for(entry in zip.entries()) {
                val prefix="assets/immersiveengineering/"
                if(entry.name.startsWith(prefix+"textures/")) texturePaths+=entry.name.removePrefix(prefix)
                if(!entry.name.startsWith(prefix+"models/") || entry.isDirectory) continue
                val bytes=zip.getInputStream(entry).use { it.readBytes() }
                val id=ResourceLocation.of("immersiveengineering:"+entry.name.removePrefix(prefix));assets.push(id,bytes)
                if(entry.name.endsWith(".json") && ModelData.read(bytes.inputStream())["loader"]==ImmersiveEngineeringSideModels.FORMAT.toString()) names+=id
            }
        }
        assertEquals(names.size,8)
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4");session::assets.forceSet(assets.box())
        val gui=GuiRenderTestUtil.create();gui.context::session.forceSet(session)
        val loader=createLoader();loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        val catalog=RemoteRegistryCatalogReader.read(catalogPath)
        ImmersiveEngineeringSideModels.register("test:ie-sides").use {
            val alternatives=mutableListOf<SingleBlockStateApply>()
            val prototypes=names.map { file ->
                val id=ResourceLocation.of(file.namespace+":"+file.path.removePrefix("models/").removeSuffix(".json"))
                val item=requireNotNull(ItemLoader(loader).loadItem(id));val parts=requireNotNull(item.parts)
                for(group in parts.groups) for(quads in group) {
                    val native=SingleBlockStateApply(BlockModel(elements=null,textures=item.textures,quads=quads))
                    native.load(gui.context.textures);alternatives+=native
                }
                assertEquals(parts.groups.size,6);assertEquals(parts.groups.sumOf { it.sumOf { it.size } },18)
                assertEquals(parts.defaultQuads().map { it.texture },Directions.VALUES.map { "#${it.name.lowercase()}_none" })
                for(value in requireNotNull(item.textures).values.filterIsInstance<ResourceLocation>()) {
                    assertTrue(value.path in texturePaths,"Missing original texture: $value")
                }
                assertEquals(item.display?.get(DisplayPositions.THIRD_PERSON_LEFT_HAND)?.translation?.y,.25f)
                requireNotNull(item.load(gui.context.textures))
            }
            gui.context.textures.prepareDummyTextures()
            prototypes.forEach { assertEquals((it.bake() as BakedModel).faces.sumOf { it.size },6) }
            assertEquals(alternatives.size,144)
            alternatives.forEach { assertEquals(requireNotNull(it.bake()).faces.sumOf { it.size },1) }
            ImmersiveEngineeringSideBlockEntity.register("test:ie-side-entities").use {
                SessionContentBridge.register("test:ie-side-content",catalog.externalContent()) { it === session }.use {
                    GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                    session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                    val position=BlockPosition(0,4,0);val chunk=requireNotNull(session.world.chunks[position.chunkPosition])
                    val block=requireNotNull(session.registries.block[ResourceLocation.of("immersiveengineering:capacitor_lv")])
                    val apply=requireNotNull(BlockStateApply.deserialize(loader.block,mapOf("model" to "immersiveengineering:block/metal_device/capacitor_lv")))
                    apply.load(gui.context.textures);gui.context.textures.prepareDummyTextures()
                    val render=requireNotNull(apply.bake());assertTrue(render is VariantPartsBlockRender)
                    val state=block.states.default;session.world[position]=state
                    val tag=(0..5).associate { "sideConfig_$it" to it%3 }
                    val entity=chunk.applyBlockEntityData(position.inChunkPosition,tag)
                    assertTrue(entity is ImmersiveEngineeringSideBlockEntity)
                    val consumer=Textures();val props=WorldRenderProps(Vec3f.EMPTY,consumer,null,arrayOfNulls(6),ByteArray(7) { -1 },ChunkMeshDetails.ALL,null)
                    render.render(props,position,state,entity,null)
                    assertEquals(consumer.values.size,6)
                    val expected=listOf("down_none","up_in","side_out","side_none","side_in","side_out").map {
                        gui.context.textures.static.create(ResourceLocation.of("immersiveengineering:textures/block/metal_device/capacitor_lv_$it.png"))
                    }
                    assertEquals(consumer.values,expected)
                    expectThrows(IllegalArgumentException::class.java) { entity!!.updateNBT(mapOf("sideConfig_0" to 99)) }
                    consumer.values.clear();render.render(props,position,state,entity,null);assertEquals(consumer.values,expected)
                    val weighted=requireNotNull(BlockStateApply.deserialize(loader.block,listOf(mapOf("model" to "immersiveengineering:block/metal_device/capacitor_lv"))))
                    weighted.load(gui.context.textures);gui.context.textures.prepareDummyTextures()
                    consumer.values.clear();requireNotNull(weighted.bake()).render(props,position,state,entity,null)
                    assertEquals(consumer.values,expected)
                }
            }
            assertFalse(ContentBlockEntities.contains(ResourceLocation.of("immersiveengineering:capacitor_lv")))
            println("IE_CONFIGURABLE_NATIVE models=8 alternatives=144 item_faces=48 world_faces=6 weighted_state=true")
        }
    }
    @Test fun `normalizer publication and geometry inheritance remain bounded`() {
        val data=mapOf<String,Any>("loader" to ImmersiveEngineeringSideModels.FORMAT.toString(),"base_name" to "test:block/cube","type" to "vertical")
        val assets=MemoryAssetsManager();val id=ResourceLocation.of("test:models/cube.json")
        lateinit var lease: AutoCloseable
        ContributionPublication.shared.prepare {
            lease=ImmersiveEngineeringSideModels.register("test:ie-sides-stage")
            assertSame(BlockModelContributions.normalize("1.20.4",assets,id,data),data)
        }
        try {
            val normalized=BlockModelContributions.normalize("1.20.4",assets,id,data)
            val block=BlockModel.deserialize(null,normalized)
            assertEquals(block.textures?.get("west_in").toString(),"test:textures/block/cube_side.png")
            assertEquals(block.textures?.get("up_in").toString(),"test:textures/block/cube_up_in.png")
            val quad=requireNotNull(block.parts).groups[Directions.UP.ordinal][0].single()
            assertEquals(quad.vertices.map { listOf(it.x,it.y,it.z,it.u,it.v) },listOf(
                listOf(1f,1f,0f,1f,0f),listOf(1f,1f,1f,1f,1f),listOf(0f,1f,1f,0f,1f),listOf(0f,1f,0f,0f,0f)))
            for(group in requireNotNull(block.parts).groups) {
                val face=group[0].single();val a=face.vertices[0];val b=face.vertices[1];val c=face.vertices[2]
                val x=(b.y-a.y)*(c.z-a.z)-(b.z-a.z)*(c.y-a.y)
                val y=(b.z-a.z)*(c.x-a.x)-(b.x-a.x)*(c.z-a.z)
                val z=(b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
                assertTrue(x*a.nx+y*a.ny+z*a.nz < 0f,"Native corners must be clockwise: ${face.direction}")
                assertEquals(face.cullFace,face.direction)
            }
            val item=ItemModel.deserialize(null,normalized)
            assertSame(ItemModel.deserialize(item,emptyMap()).parts,item.parts)
            for(bad in listOf(data+mapOf("type" to "unknown"),data+mapOf("base_name" to "test:../escape"),data+mapOf("unknown" to 1))) {
                expectThrows(IllegalArgumentException::class.java) { ImmersiveEngineeringSideModels.normalize(bad) }
            }
        } finally { lease.close() }
        assertSame(BlockModelContributions.normalize("1.20.4",assets,id,data),data)
    }
    private class Textures : BlockVertexConsumer {
        val values=mutableListOf<ShaderTexture>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) { values+=texture }
    }
}
