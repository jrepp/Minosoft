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
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.render.AssemblyBlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile

class NeoForgeCompositeModelsIntegrationTest {
    @Test fun `all pinned Mekanism Generators and IE composites retain child geometry through native loaders`() {
        val root=System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of) ?: throw SkipException("Set pinned Mekanism pack")
        val ie=System.getenv("MINOSOFT_IE_ARTIFACT")?.let(Path::of) ?: throw SkipException("Set pinned IE artifact")
        val target=NeoForgePackPreflight.inspect(root)
        assertEquals(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(ie)).joinToString("") { "%02x".format(it) },
            "7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795")
        val assets=MemoryAssetsManager();val names=mutableListOf<ResourceLocation>()
        for(path in target.sources.map { it.path }+listOf(ie)) ZipFile(path.toFile()).use { zip ->
            for(entry in zip.entries()) {
                if(entry.isDirectory || !entry.name.startsWith("assets/") || "/models/" !in entry.name) continue
                val local=entry.name.removePrefix("assets/");val id=ResourceLocation.of(local.substringBefore('/')+":"+local.substringAfter('/'))
                val bytes=zip.getInputStream(entry).use { it.readBytes() };assets.push(id,bytes)
                if(entry.name.endsWith(".json") && ModelData.read(bytes.inputStream())["loader"]==NeoForgeCompositeModels.FORMAT.toString()) names+=id
            }
        }
        assertEquals(names.count { it.namespace=="mekanism" },82)
        assertEquals(names.count { it.namespace=="mekanismgenerators" },1)
        assertEquals(names.count { it.namespace=="immersiveengineering" },4)
        assets.push(ResourceLocation.of("minecraft:models/block/block.json"),"{}")
        IT.VERSION
        val session=createSession(version="1.20.4");session::assets.forceSet(assets.box())
        val gui=GuiRenderTestUtil.create();gui.context::session.forceSet(session)
        val loader=createLoader();loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        NeoForgeCompositeModels.register("test:composite-corpus").use {
            NeoForgeObjModels.register("test:composite-obj").use {
                val itemLoader=ItemLoader(loader);var totalFaces=0;var totalChildren=0
                for(file in names) {
                    val id=ResourceLocation.of(file.namespace+":"+file.path.removePrefix("models/").removeSuffix(".json"))
                    val block=requireNotNull(loader.block.loadReference(id))
                    val assembly=requireNotNull(block.assembly) { "Missing native assembly: $id" }
                    fun faces(model: BlockModel): Int = model.assembly?.children?.values?.sumOf(::faces)
                        ?: (model.elements.orEmpty().sumOf { it.faces.size }+model.quads.orEmpty().size)
                    val expected=faces(block);assertTrue(expected>0,"Empty original composite: $id")
                    val item=requireNotNull(itemLoader.loadItem(id));assertTrue(item.hasGeometry)
                    assertEquals(item.assembly?.children?.keys,assembly.children.keys)
                    val prototype=requireNotNull(item.load(gui.context.textures))
                    val apply=if(id.path.startsWith("block/")) requireNotNull(BlockStateApply.deserialize(loader.block,mapOf("model" to id.toString()))) else BlockStateApply.expand(SingleBlockStateApply(block))
                    apply.load(gui.context.textures);gui.context.textures.prepareDummyTextures()
                    val render=requireNotNull(apply.bake());assertTrue(render is AssemblyBlockRender)
                    assertNotNull(prototype.bake())
                    val state=requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                    val consumer=Counting();val props=WorldRenderProps(Vec3f.EMPTY,consumer,null,arrayOfNulls(6),ByteArray(7) { -1 },ChunkMeshDetails.ALL,null)
                    render.render(props,BlockPosition(0,0,0),state,null,null)
                    assertEquals(consumer.count,expected,"Dropped native geometry: $id")
                    totalFaces+=expected;totalChildren+=assembly.children.size
                }
                println("NEOFORGE_COMPOSITE_NATIVE models=${names.size} direct_children=$totalChildren world_faces=$totalFaces")
            }
        }
    }
    private class Counting : BlockVertexConsumer {
        var count=0
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) { count++ }
    }
}
