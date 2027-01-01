/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.render.SelectedBlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Random
import java.util.zip.ZipFile
import javax.imageio.ImageIO

class MekanismQIOModelsIntegrationTest {
    private val zero=BlockPosition(0,0,0)
    private fun fixture(run: (NativeSpriteTestRig)->Unit) {
        val pack=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set original pack")))
        IT.VERSION;val assets=MemoryAssetsManager()
        ZipFile(pack.sources.single {it.artifact.mods.single().id=="mekanism"}.path.toFile()).use {zip ->
            for(entry in zip.entries()) {
                val name=entry.name
                if((name.startsWith("assets/mekanism/models/block/") && name.endsWith(".json")) ||
                    MekanismQIOModels.BLOCKS.any {name=="assets/mekanism/blockstates/${it.path}.json"} || name=="assets/mekanism/${MekanismPrimaryColors.resource.path}")
                    assets.push(ResourceLocation.of("mekanism:"+name.removePrefix("assets/mekanism/")),zip.getInputStream(entry).use {it.readBytes()})
            }
        }
        assets.push(ResourceLocation.of("minecraft:models/block/block.json"),"{}")
        assets.push(ResourceLocation.of("minecraft:models/block/cube_all.json"),"""{"textures":{"particle":"#all"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"down":{"texture":"#all"},"up":{"texture":"#all"},"north":{"texture":"#all"},"south":{"texture":"#all"},"west":{"texture":"#all"},"east":{"texture":"#all"}}}]}""")
        val rig=NativeSpriteTestRig(assets,1)
        MekanismQIOModels.register("test:qio-models").use { NeoForgeCompositeModels.register("test:qio-composites").use { NeoForgeElementLighting.register("test:qio-light").use {
            SessionContentBridge.register("test:qio-content",pack.content){it===rig.session}.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(rig.session))
                rig.session.events.fire(RegistriesLoadEvent(rig.session,rig.session.registries,RegistriesLoadEvent.States.POST))
                run(rig)
            }
        }}}
        for(id in MekanismQIOModels.BLOCKS)assertFalse(BlockModelContributions.contains(id))
    }
    @Test fun `all original QIO visual packets drive colors emission and omitted tag resets atomically`() {
        val root=Path.of(System.getenv("MINOSOFT_QIO_VISUAL_FIXTURES") ?: throw SkipException("Set original QIO fixtures"))
        val records=ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["qioVisuals"]
        assertEquals(records.size(),5)
        fixture {rig -> MekanismTileUpdates.register("test:qio-wire").use {
            var packets=0
            fun replay(receipt: com.fasterxml.jackson.databind.JsonNode) {
                val name=receipt["file"].asText();require(Path.of(name).nameCount==1)
                val path=root.resolve(name);require(Files.size(path)<=65536);val bytes=Files.readAllBytes(path)
                assertEquals(bytes.size,receipt["bytes"].asInt());assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),receipt["sha256"].asText())
                assertTrue(ClientPayloadChannels.dispatch(rig.session,MekanismTileUpdates.channel,bytes));packets++
            }
            for(record in records) {
                val block=requireNotNull(rig.session.registries.block[ResourceLocation.of(record["block"].asText())]);rig.session.world[zero]=block.states.default
                val entity=requireNotNull(rig.session.world.chunks[zero.chunkPosition]).applyBlockEntityData(zero.inChunkPosition,emptyMap()) as MekanismQIOBlockEntity
                replay(record["initial"]);assertEquals(entity.visuals(),MekanismQIOBlockEntity.Visuals())
                for(sample in record["samples"]) {
                    replay(sample["packet"]);assertEquals(entity.visuals(),MekanismQIOBlockEntity.Visuals(sample["emitting"].asBoolean(),sample["color"].asInt()))
                    assertEquals(entity.modelTints().array,intArrayOf(0xffffff,sample["rgb"].asInt()))
                    val detached=entity.modelTints().array;detached[1]=0;assertEquals(entity.modelTints().array[1],sample["rgb"].asInt())
                    val accepted=entity.visuals()
                    for(bad in listOf(mapOf("emitting" to 2.toByte()),mapOf("emitting" to 1),mapOf("color" to 1.toByte()),mapOf("emitting" to 1.toByte(),"color" to "red"))) {
                        expectThrows(IllegalArgumentException::class.java){entity.updateNBT(bad)};assertSame(entity.visuals(),accepted)
                    }
                }
                replay(record["reset"]);assertEquals(entity.visuals(),MekanismQIOBlockEntity.Visuals());assertEquals(entity.modelTints().array[1],0xffffff)
                entity.updateNBT(mapOf("color" to -1));assertEquals(entity.visuals().color,17)
                entity.updateNBT(mapOf("color" to 18));assertEquals(entity.visuals().color,0)
            }
            assertEquals(packets,118)
        };assertFalse(ClientPayloadChannels.dispatch(rig.session,MekanismTileUpdates.channel,byteArrayOf()))}
    }
    @Test fun `all source QIO states bake and adapter alternatives retain exact rotated source geometry and emissive materials`() {
        fixture {rig ->
            for(id in MekanismQIOModels.BLOCKS) {
                val block=requireNotNull(rig.session.registries.block[id]);val prototype=requireNotNull(rig.loader.block.loadState(block))
                rig.gui.context.textures.prepareDummyTextures();prototype.bake(rig.gui.context,block)
                for(state in block.states) {
                    rig.session.world[zero]=state
                    val entity=requireNotNull(rig.session.world.chunks[zero.chunkPosition]).applyBlockEntityData(zero.inChunkPosition,emptyMap()) as MekanismQIOBlockEntity
                    val render=requireNotNull(state.model);assertTrue(render is SelectedBlockRender)
                    for(emitting in listOf(false,true)) {
                        entity.updateNBT(mapOf<String,Any>("emitting" to (if(emitting)1 else 0).toByte(),"color" to 4))
                        val actual=Capture();val props=WorldRenderProps(Vec3f.EMPTY,actual,Random(1),arrayOfNulls(6),ByteArray(7),ChunkMeshDetails.ALL,null)
                        assertTrue(render.render(props,zero,state,entity,null));assertTrue(actual.faces.isNotEmpty(),"$id $state")
                        if(id.path!="qio_redstone_adapter")continue
                        val active=state.properties.entries.single {it.key.toString()=="active"}.value.toString()=="true"
                        val facing=state.properties.entries.single {it.key.toString()=="facing"}.value.toString().lowercase()
                        val variant=ModelData.read(rig.session.assets[ResourceLocation.of("mekanism:blockstates/qio_redstone_adapter.json")])["variants"] as Map<*,*>
                        @Suppress("UNCHECKED_CAST") val source=variant.entries.single {it.key.toString().split(",").toSet()==setOf("active=$active","facing=$facing")}.value as Map<String,Any>
                        val name=if(!active)"qio_redstone_adapter_offline" else if(emitting)"qio_redstone_adapter_lit" else "qio_redstone_adapter_unlit"
                        val expectedApply=SingleBlockStateApply.deserialize(requireNotNull(rig.loader.block.loadBlock(ResourceLocation.of("mekanism:block/$name"))),source)
                        expectedApply.load(rig.gui.context.textures);rig.gui.context.textures.prepareDummyTextures()
                        val expected=Capture();requireNotNull(expectedApply.bake()).render(expected,state,entity.modelTints(),Vec3f.EMPTY,ByteArray(7))
                        assertEquals(actual.faces,expected.faces,"$active $facing $emitting")
                        assertSame(render.getParticleTexture(null,zero),requireNotNull(expectedApply.bake()).getParticleTexture(null,zero))
                    }
                }
            }
        }
    }
    @Test fun `primary atlas honors eighteenth marker transparent defaults partial alpha and opaque black`() {
        val assets=MemoryAssetsManager();assertEquals(MekanismPrimaryColors.load(assets),MekanismPrimaryColors.defaults)
        fun push(image: BufferedImage) {val out=ByteArrayOutputStream();ImageIO.write(image,"png",out);assets.push(MekanismPrimaryColors.resource,out.toByteArray());image.flush()}
        val image=BufferedImage(16,2,BufferedImage.TYPE_INT_ARGB);image.setRGB(0,0,0xff000000.toInt());image.setRGB(1,0,0x01123456);image.setRGB(1,1,0xff654321.toInt());push(image)
        val colors=MekanismPrimaryColors.load(assets);assertEquals(colors[0],0);assertEquals(colors[1],0x123456);assertEquals(colors[2],MekanismPrimaryColors.defaults[2]);assertEquals(colors[17],0x654321)
        push(BufferedImage(15,2,BufferedImage.TYPE_INT_ARGB));assertEquals(MekanismPrimaryColors.load(assets),MekanismPrimaryColors.defaults)
    }
    @Test fun `document replacement clears source selection and owned normalization retires without claiming ordinary models`() {
        val assets=MemoryAssetsManager();val resource=ResourceLocation.of("mekanism:models/block/qio_redstone_adapter.json")
        val source=mapOf("loader" to "mekanism:data_based","no_data" to "test:off","emitting" to "test:on")
        val ordinary=mapOf("parent" to "test:custom")
        MekanismQIOModels.register("test:qio-documents").use {
            assertEquals(BlockModelContributions.normalize("1.20.4",assets,resource,source),mapOf("parent" to "test:off"))
            assertSame(BlockModelContributions.normalize("1.20.4",assets,resource,ordinary),ordinary)
            expectThrows(IllegalArgumentException::class.java){BlockModelContributions.normalize("1.20.3",assets,resource,source)}
            for(bad in listOf(source+mapOf("emitting" to "test:../escape"),source+mapOf("unknown_condition" to "test:on"),source-mapOf("emitting" to "test:on").keys))expectThrows(IllegalArgumentException::class.java){MekanismQIOModels.definition(bad)}
        }
        assertSame(BlockModelContributions.normalize("1.20.4",assets,resource,source),source)
    }
    @Test fun `native model selection copies alternatives forwards defaults and isolates entity palettes from biome caches`() {
        fixture {rig ->
            val block=requireNotNull(rig.session.registries.block[MekanismQIOModels.BLOCKS.last()]);val state=block.states.default
            val entity=MekanismQIOBlockEntity(rig.session,zero,state){MekanismPrimaryColors.defaults};entity.updateNBT(mapOf("color" to 0))
            val textures=listOf("off","on").map {rig.gui.context.textures.static.create(ResourceLocation.of("test:$it"))};rig.gui.context.textures.prepareDummyTextures()
            val calls=mutableListOf<Int>();var selected=0;var particle=0
            val empty=requireNotNull(SingleBlockStateApply(de.bixilon.minosoft.gui.rendering.models.block.BlockModel(elements=emptyList(),textures=emptyMap())).bake())
            val choices=(0..1).map {index -> object : de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockRender by empty {
                override val particle get()=textures[index]
                override fun getParticleTexture(random: Random?,position: BlockPosition)=textures[index]
                override fun render(props: WorldRenderProps,position: BlockPosition,state: de.bixilon.minosoft.data.registries.blocks.state.BlockState,entity: de.bixilon.minosoft.data.entities.block.BlockEntity?,tints: de.bixilon.minosoft.data.text.formatting.color.RGBArray?): Boolean {
                    assertNull(props.tintCache);assertEquals(requireNotNull(tints).array,intArrayOf(0xffffff,0x404040));calls+=index;return true
                }
                override fun render(consumer: BlockVertexConsumer,state: de.bixilon.minosoft.data.registries.blocks.state.BlockState,tints: de.bixilon.minosoft.data.text.formatting.color.RGBArray?,offset: Vec3f?,light: ByteArray?) {calls+=index}
            }}.toMutableList()
            val model=SelectedBlockRender(choices,{selected},{particle});choices.clear()
            val tintCache=de.bixilon.minosoft.gui.rendering.tint.sampler.TerrainTintCache({_,_ ->de.bixilon.minosoft.data.text.formatting.color.RGBArray(intArrayOf(0xffffff,0xff00ff))},{_,_ ->RGBColor(0xff00ff)})
            val props=WorldRenderProps(Vec3f.EMPTY,Capture(),Random(1),arrayOfNulls(6),ByteArray(7),ChunkMeshDetails.ALL,null,tintCache=tintCache)
            assertTrue(model.render(props,zero,state,entity,null));selected=1;assertTrue(model.render(props,zero,state,entity,null));model.render(Capture(),state,null,Vec3f.EMPTY,ByteArray(7))
            assertEquals(calls,listOf(0,1,1));assertSame(model.getParticleTexture(null,zero),textures[0]);particle=1;assertSame(model.getParticleTexture(null,zero),textures[1])
            selected=2;expectThrows(IllegalArgumentException::class.java){model.render(props,zero,state,entity,null)};assertEquals(calls.size,3)
            expectThrows(IllegalArgumentException::class.java){SelectedBlockRender(emptyList(),{0})}
            expectThrows(IllegalArgumentException::class.java){SelectedBlockRender(List(17){empty},{0})}
        }
    }
    private class Capture : BlockVertexConsumer {
        val faces=mutableListOf<List<Any>>()
        override fun addQuad(offset: Vec3f,positions: FloatArray,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray)=addQuad(offset,positions,uv,texture,light,tint.rgba(),ao)
        override fun addQuad(offset: Vec3f,positions: FloatArray,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBAColor,ao: IntArray) {assertTrue(positions.all(Float::isFinite));faces+=listOf(positions.toList(),texture,light,tint.rgb,ao.toList())}
    }
}
