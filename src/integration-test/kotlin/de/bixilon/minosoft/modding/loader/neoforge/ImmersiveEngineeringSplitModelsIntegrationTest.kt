/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragmentState
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.render.FragmentBlockRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.sqrt

class ImmersiveEngineeringSplitModelsIntegrationTest {
    @Test fun `all original static split definitions retain cell geometry and native baking`() {
        val path=System.getenv("MINOSOFT_IE_ARTIFACT")?.let(Path::of) ?: throw SkipException("Set pinned IE artifact")
        assertEquals(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).joinToString("") { "%02x".format(it) },
            "7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795")
        val assets=MemoryAssetsManager();val names=linkedMapOf<ResourceLocation,Map<String,Any>>()
        ZipFile(path.toFile()).use { zip ->
            for(entry in zip.entries()) {
                val prefix="assets/immersiveengineering/"
                if(!entry.name.startsWith(prefix+"models/") || entry.isDirectory) continue
                val bytes=zip.getInputStream(entry).use { it.readBytes() }
                val id=ResourceLocation.of("immersiveengineering:"+entry.name.removePrefix(prefix));assets.push(id,bytes)
                if(entry.name.endsWith(".json")) {
                    val data=ModelData.read(bytes.inputStream())
                    if(data["loader"]==ImmersiveEngineeringSplitModels.FORMAT.toString()) names[id]=data
                }
            }
        }
        assets.push(ResourceLocation.of("minecraft:models/block/block.json"),"{}")
        assertEquals(names.size,51)
        IT.VERSION
        val session=createSession(version="1.20.4");session::assets.forceSet(assets.box())
        val gui=GuiRenderTestUtil.create();gui.context::session.forceSet(session)
        val loader=createLoader();loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        ImmersiveEngineeringSplitModels.register("test:ie-static-split").use {
            OriginalModelSplitter(path).use { original ->
                var static=0;var dynamic=0;var faces=0;var cells=0
                for((file,data) in names) {
                    if(data["dynamic"]==true) {
                        expectThrows(IllegalArgumentException::class.java) { ImmersiveEngineeringSplitModels.normalize(session.assets,data) }
                        dynamic++;continue
                    }
                    val normalized=BlockModelContributions.normalize("1.20.4",session.assets,file,data)
                    val model=ItemModel.deserialize(null,normalized);val pieces=requireNotNull(model.fragments)
                    val quads=requireNotNull(model.quads)
                    val reference=original.split(quads,pieces.parts.keys.toList())
                    val actual=pieces.parts.filterValues { it.isNotEmpty() }
                    assertEquals(actual.keys,reference.keys,"Fragment ownership: $file")
                    for((cell,expected) in reference) {
                        val expectedMoments=moments(expected.map { quads[it.source].texture to it.vertices })
                        val actualMoments=moments(actual.getValue(cell).map { quad -> quad.texture to quad.vertices.map { v -> doubleArrayOf(v.x.toDouble(),v.y.toDouble(),v.z.toDouble(),v.u.toDouble(),v.v.toDouble()) } })
                        assertEquals(actualMoments.keys,expectedMoments.keys,"Materials at $file $cell")
                        for((texture,values) in expectedMoments) for(index in values.indices) {
                            val found=actualMoments.getValue(texture)[index]
                            assertTrue(abs(found-values[index])<=0.0002*(1+abs(values[index])),"Geometry/UV moment $index at $file $cell $texture: $found vs ${values[index]}")
                        }
                    }
                    val id=ResourceLocation.of(file.namespace+":"+file.path.removePrefix("models/").removeSuffix(".json"))
                    val apply=requireNotNull(BlockStateApply.deserialize(loader.block,mapOf("model" to id.toString())))
                    apply.load(gui.context.textures);gui.context.textures.prepareDummyTextures()
                    val render=requireNotNull(apply.bake());assertTrue(render is FragmentBlockRender)
                    val state=requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                    var selected: ModelFragments.Cell?=null
                    val entity=object : BlockEntity(session,BlockPosition(0,0,0),state), ModelFragmentState {
                        override fun modelFragmentCell()=selected
                    }
                    val consumer=CountingConsumer()
                    val props=WorldRenderProps(Vec3f.EMPTY,consumer,null,arrayOfNulls(6),ByteArray(7) { -1 },ChunkMeshDetails.ALL,null)
                    render.render(props,entity.position,state,entity,null);assertEquals(consumer.count,quads.size)
                    for((cell,geometry) in pieces.parts) {
                        selected=cell;consumer.count=0
                        render.render(props,entity.position,state,entity,null);assertEquals(consumer.count,geometry.size,"World selection: $file $cell")
                    }
                    selected=ModelFragments.Cell(16,16,16);consumer.count=0
                    assertFalse(render.render(props,entity.position,state,entity,null));assertEquals(consumer.count,0)
                    assertNotNull(model.load(gui.context.textures)?.bake())
                    faces+=pieces.parts.values.sumOf { it.size };cells+=pieces.parts.size;static++
                }
                assertEquals(static,44);assertEquals(dynamic,7)
                println("IE_STATIC_SPLIT_NATIVE models=$static cells=$cells faces=$faces dynamic_rejected=$dynamic original_splitter_compared=true")
            }
        }
        val sample=names.entries.first()
        assertSame(BlockModelContributions.normalize("1.20.4",session.assets,sample.key,sample.value),sample.value)
    }
    private class CountingConsumer : BlockVertexConsumer {
        var count=0
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) { count++ }
    }
    private fun moments(faces: List<Pair<String,List<DoubleArray>>>): Map<String,DoubleArray> {
        val result=linkedMapOf<String,DoubleArray>()
        for((texture,points) in faces) {
            val total=result.getOrPut(texture) { DoubleArray(6) }
            for(indices in listOf(listOf(0,1,2),listOf(0,2,3))) {
                val a=points[indices[0]];val b=points[indices[1]];val c=points[indices[2]]
                val x=(b[1]-a[1])*(c[2]-a[2])-(b[2]-a[2])*(c[1]-a[1])
                val y=(b[2]-a[2])*(c[0]-a[0])-(b[0]-a[0])*(c[2]-a[2])
                val z=(b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
                val area=sqrt(x*x+y*y+z*z)/2
                total[0]+=area
                for(index in 0..4) total[index+1]+=area*(a[index]+b[index]+c[index])/3
            }
        }
        return result
    }
}
