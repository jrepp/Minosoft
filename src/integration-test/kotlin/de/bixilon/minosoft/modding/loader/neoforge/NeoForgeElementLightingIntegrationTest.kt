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

class NeoForgeElementLightingIntegrationTest {
    @Test fun `all original codec light channels and AO values become bounded native face data`() {
        val root = Path.of(System.getenv("MINOSOFT_MODEL_LIGHT_FIXTURES") ?: throw SkipException("Set original model-light fixtures"))
        val corpus = com.fasterxml.jackson.databind.ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["modelLighting"]
        assertEquals(corpus.size(),512)
        for(sample in corpus) {
            val extra = mapOf("block_light" to sample["input"]["block_light"].asInt(),"sky_light" to sample["input"]["sky_light"].asInt(),"ambient_occlusion" to sample["input"]["ambient_occlusion"].asBoolean())
            val raw = mapOf("from" to listOf(0,0,0),"to" to listOf(16,16,16),"faces" to mapOf("up" to mapOf("texture" to "#body")),"neoforge_data" to extra)
            val value = requireNotNull(de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement.deserialize(NeoForgeElementLighting.element(raw))).faces.getValue(de.bixilon.minosoft.data.direction.Directions.UP).lighting
            assertEquals(value.block,sample["block"].asInt());assertEquals(value.sky,sample["sky"].asInt());assertEquals(value.ambientOcclusion,sample["ambientOcclusion"].asBoolean())
            assertEquals(sample["color"].asInt(),-1)
        }
    }
    @Test fun `original opaque chemical shells retain tier geometry and authored lighting in item and world loaders`() {
        val target=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned Mekanism pack")))
        val assets=MemoryAssetsManager()
        for(path in target.sources.map { it.path }) ZipFile(path.toFile()).use { zip ->
            for(entry in zip.entries()) {
                if(entry.isDirectory || !entry.name.startsWith("assets/") || "/models/" !in entry.name) continue
                val local=entry.name.removePrefix("assets/");val id=ResourceLocation.of(local.substringBefore('/')+":"+local.substringAfter('/'))
                assets.push(id,zip.getInputStream(entry).use { it.readBytes() })
            }
        }
        assets.push(ResourceLocation.of("minecraft:models/block/block.json"),"{}")
        assets.push(ResourceLocation.of("minecraft:models/block/cube_all.json"),"{\"parent\":\"minecraft:block/block\"}")
        IT.VERSION
        val session=createSession(version="1.20.4");session::assets.forceSet(assets.box())
        val gui=GuiRenderTestUtil.create();gui.context::session.forceSet(session)
        val loader=createLoader();loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        NeoForgeElementLighting.register("test:element-light-corpus").use {
            val itemLoader=ItemLoader(loader)
            for(tier in listOf("basic","advanced","elite","ultimate","creative")) {
                val id = ResourceLocation.of("mekanism:block/chemical_tank/$tier")
                val block=requireNotNull(loader.block.loadReference(id));assertEquals(block.elements.orEmpty().sumOf { it.faces.size },47)
                assertEquals(block.elements.orEmpty().flatMap { it.faces.values }.count { it.lighting.block==15 && it.lighting.sky==15 },2)
                assertTrue(block.elements.orEmpty().flatMap { it.faces.values }.all { it.tintIndex == -1 },"Chemical tiers use valve textures rather than a synthetic tier tint")
                val item = requireNotNull(itemLoader.loadItem(ResourceLocation.of("mekanism:item/${tier}_chemical_tank")))
                assertEquals(item.elements.orEmpty().sumOf { it.faces.size },47)
                val prototype = requireNotNull(item.load(gui.context.textures))
                for(rotation in listOf(0,90,180,270)) {
                    val apply = requireNotNull(BlockStateApply.deserialize(loader.block,mapOf("model" to id.toString(),"y" to rotation)))
                    apply.load(gui.context.textures);gui.context.textures.prepareDummyTextures()
                    val render=requireNotNull(apply.bake());val consumer=Lights()
                    val state=requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                    render.render(WorldRenderProps(Vec3f.EMPTY,consumer,null,arrayOfNulls(6),ByteArray(7),ChunkMeshDetails.ALL,null),BlockPosition(0,0,0),state,null,null)
                    assertEquals(consumer.values.size,47);assertEquals(consumer.values.count { it==255 },2);assertEquals(consumer.values.count { it==0 },45)
                }
                val consumer = Lights();val render = prototype.bake()
                render.render(Vec3f.EMPTY,consumer,de.bixilon.minosoft.data.container.stack.ItemStack(requireNotNull(session.registries.item[ResourceLocation.of("minecraft:stone")])),null)
                assertEquals(consumer.values.size,47);assertEquals(consumer.values.count { it==255 },2)
            }
            val plain = mapOf("elements" to emptyList<Any>())
            assertSame(de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions.normalize({ error("Ordinary model documents must not force a session version") },session.assets,ResourceLocation.of("test:plain"),plain),plain)
        }
        val raw = mapOf("elements" to listOf(mapOf("from" to listOf(0,0,0),"to" to listOf(16,16,16),"faces" to mapOf("up" to mapOf("texture" to "#body")),"neoforge_data" to mapOf("block_light" to 15))))
        assertSame(de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions.normalize("1.20.4",session.assets,ResourceLocation.of("test:retired"),raw),raw)
    }
    private class Lights : BlockVertexConsumer {
        val values=mutableListOf<Int>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) { values += light }
    }
}
