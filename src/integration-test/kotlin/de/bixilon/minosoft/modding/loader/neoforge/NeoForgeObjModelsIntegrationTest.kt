/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.assets.minecraft.MinecraftPackFormat.packFormat
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelPrototype
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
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

class NeoForgeObjModelsIntegrationTest {
    @Test fun `all original static IE OBJ definitions load and bake with native inherited model data`() {
        val path=System.getenv("MINOSOFT_IE_ARTIFACT")?.let(Path::of) ?: throw SkipException("Set pinned IE artifact")
        val hash=Files.newInputStream(path).use { input ->
            val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(8192)
            while(true) { val read=input.read(buffer);if(read<0) break;digest.update(buffer,0,read) }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        assertEquals(hash,"7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795")
        val assets=MemoryAssetsManager();val names=mutableListOf<ResourceLocation>()
        ZipFile(path.toFile()).use { zip ->
            for(entry in zip.entries()) {
                val prefix="assets/immersiveengineering/"
                if(!entry.name.startsWith(prefix+"models/") || entry.isDirectory) continue
                val id=ResourceLocation.of("immersiveengineering:"+entry.name.removePrefix(prefix))
                val bytes=zip.getInputStream(entry).use { it.readNBytes(1_048_577) };require(bytes.size<=1_048_576)
                assets.push(id,bytes)
                if(entry.name.endsWith(".json") && ModelData.read(bytes.inputStream())["loader"]=="neoforge:obj") names+=id
            }
        }
        assertEquals(names.size,127)
        assets.push(ResourceLocation.of("minecraft:models/block/block.json"),"{}")
        IT.VERSION
        val session=createSession(version="1.20.4");session::assets.forceSet(assets.box(session.version.packFormat))
        val gui=GuiRenderTestUtil.create();gui.context::session.forceSet(session)
        val loader=createLoader();loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        val items=ItemLoader(loader);val prototypes=mutableListOf<Pair<ItemModelPrototype,Int>>()
        val lease=NeoForgeObjModels.register("test:ie-obj")
        try {
            expectThrows(IllegalArgumentException::class.java) { NeoForgeObjModels.register("test:ie-obj-duplicate") }
            var corners=0;var blockModels=0
            for(file in names) {
                val name=ResourceLocation.of(file.namespace+":"+file.path.removePrefix("models/").removeSuffix(".json"))
                val item=requireNotNull(items.loadItem(name)) { "Original static item model failed: $name" }
                val quads=requireNotNull(item.quads) { "Model normalization lost explicit geometry: $name" }
                assertTrue(quads.isNotEmpty());corners+=quads.size
                prototypes+=requireNotNull(item.load(gui.context.textures)) to quads.size
                if(name.path.startsWith("block/")) {
                    val block=requireNotNull(loader.block.loadBlock(name))
                    assertEquals(block.quads?.size,quads.size);blockModels++
                }
            }
            assertEquals(corners,10488)
            gui.context.textures.prepareDummyTextures()
            for((prototype,expected) in prototypes) {
                val baked=prototype.bake() as BakedModel
                assertEquals(baked.faces.sumOf { it.size },expected,"Resolved native textures must retain every face")
            }
            println("IE_STATIC_OBJ_NATIVE models=${names.size} faces=$corners block_definitions=$blockModels")
            val sample=ResourceLocation.of("immersiveengineering:models/block/alu_slope_item.json")
            val raw=ModelData.read(assets[sample]);val normalized=BlockModelContributions.normalize("1.20.4",session.assets,sample,raw)
            assertFalse("loader" in normalized);assertFalse("model" in normalized);assertTrue("minosoft:quads" in normalized)
        } finally { lease.close() }
        val sample=names.first();val raw=ModelData.read(assets[sample])
        assertSame(BlockModelContributions.normalize("1.20.4",session.assets,sample,raw),raw)
    }
    @Test fun `owned model normalization respects staged publication geometry overrides and child texture binding`() {
        val base=MemoryAssetsManager();val high=MemoryAssetsManager();val assets=PriorityAssetsManager(high,base)
        val model=ResourceLocation.of("test:models/base.json")
        val data=mapOf<String,Any>("loader" to "neoforge:obj","model" to "test:models/triangle.obj","flip_v" to true,
            "textures" to mapOf("surface" to "test:block/red"))
        val obj="mtllib triangle.mtl\nusemtl face\nv 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\nf 1/1 2/2 3/3\n"
        base.push(ResourceLocation.of("test:models/triangle.obj"),obj)
        base.push(ResourceLocation.of("test:models/triangle.mtl"),"newmtl face\nmap_Kd #surface\n")
        val publication=ContributionPublication.shared
        lateinit var lease: AutoCloseable
        publication.prepare {
            lease=NeoForgeObjModels.register("test:obj-publication")
            assertSame(BlockModelContributions.normalize("1.20.4",assets,model,data),data)
        }
        try {
            val normalized=BlockModelContributions.normalize("1.20.4",assets,model,data)
            val parent=ItemModel.deserialize(null,normalized)
            val child=ItemModel.deserialize(parent,mapOf("textures" to mapOf("surface" to "test:block/blue")))
            assertEquals(child.textures?.get("surface").toString(),"test:textures/block/blue.png")
            assertEquals(child.quads?.single()?.texture,"#surface")
            val gui=GuiRenderTestUtil.create()
            val block=BlockModel(elements=null,textures=child.textures,quads=child.quads)
            val direct=SingleBlockStateApply(block);val rotated=SingleBlockStateApply(block,uvLock=true,x=1,y=1)
            direct.load(gui.context.textures);rotated.load(gui.context.textures);gui.context.textures.prepareDummyTextures()
            val originalFace=requireNotNull(direct.bake()).faces[Directions.SOUTH.ordinal].single()
            val turnedFace=requireNotNull(rotated.bake()).faces[Directions.UP.ordinal].single()
            assertEquals(turnedFace.positions.take(3),listOf(1f,0f,0f))
            assertEquals(turnedFace.positions.takeLast(3),listOf(0f,0f,0f))
            assertTrue(turnedFace.uv.raw.contentEquals(originalFace.uv.raw),"Explicit UV corners remain attached through state rotation")
            high.push(ResourceLocation.of("test:models/triangle.obj"),obj.replace("v 0 1 0","v 0 2 0"))
            val changed=ItemModel.deserialize(null,BlockModelContributions.normalize("1.20.4",assets,model,data))
            assertEquals(changed.quads?.single()?.vertices?.first()?.y,2f)
            high.push(ResourceLocation.of("test:models/alternate.mtl"),"newmtl face\nmap_Kd test:block/alternate\n")
            val replacement=data+mapOf("mtl_override" to "alternate.mtl")
            assertEquals(ItemModel.deserialize(null,BlockModelContributions.normalize("1.20.4",assets,model,replacement)).quads?.single()?.texture,"test:block/alternate")
            high.push(ResourceLocation.of("test:models/alternate.mtl"),"newmtl face\n")
            assertEquals(ItemModel.deserialize(null,BlockModelContributions.normalize("1.20.4",assets,model,replacement)).quads?.single()?.texture,"minecraft:missingno")
            expectThrows(IllegalArgumentException::class.java) {
                BlockModelContributions.normalize("1.20.4",assets,model,data+mapOf("model" to "test:../private.obj"))
            }
            publication.withdraw {
                lease.close()
                assertTrue("minosoft:quads" in BlockModelContributions.normalize("1.20.4",assets,model,data))
            }
            assertSame(BlockModelContributions.normalize("1.20.4",assets,model,data),data)
        } finally { lease.close() }
    }

    @Test fun `original Mekanism static tool OBJ accepts its unused untextured material declaration`() {
        val root=System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of) ?: throw SkipException("Set pinned Mekanism pack")
        val target=NeoForgePackPreflight.inspect(root)
        val source=target.sources.single { it.artifact.mods.single().id=="mekanism" }
        val assets=MemoryAssetsManager()
        ZipFile(source.path.toFile()).use { zip ->
            for(name in listOf("models/item/meka_tool_left.json","models/entity/mekatool_left.obj","models/entity/mekatool_left.mtl")) {
                assets.push(ResourceLocation.of("mekanism:$name"),zip.getInputStream(requireNotNull(zip.getEntry("assets/mekanism/$name"))).use { it.readBytes() })
            }
        }
        val file=ResourceLocation.of("mekanism:models/item/meka_tool_left.json")
        NeoForgeObjModels.register("test:mek-static-obj").use {
            val raw=ModelData.read(assets[file]);val normalized=BlockModelContributions.normalize("1.20.4",assets,file,raw)
            val model=ItemModel.deserialize(null,normalized)
            assertEquals(model.quads?.size,102)
            assertTrue(requireNotNull(model.quads).all { quad -> quad.vertices.all { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() } })
        }
    }

}
