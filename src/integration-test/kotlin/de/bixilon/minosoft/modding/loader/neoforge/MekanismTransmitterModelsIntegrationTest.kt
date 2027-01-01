/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.directory.DirectoryAssetsManager
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.models.block.state.render.VariantPartsBlockRender
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.ExternalModAssetsManager
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class MekanismTransmitterModelsIntegrationTest {
    @Test fun `all twenty two transmitter items and native chunk hosts render original parts textures and colored glass`() {
        val root=System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of) ?: throw SkipException("Set pinned pack")
        val consumer=System.getenv("MINOSOFT_BUCKET_CONSUMER_ASSETS")?.let(Path::of) ?: throw SkipException("Set consumer resources")
        val target=NeoForgePackPreflight.inspect(root)
        val framework=NeoForgeLoaderAssets.manager(requireNotNull(target.loaderAssets));framework.load(null)
        val vanilla=DirectoryAssetsManager(consumer);vanilla.load(null)
        val mods=target.sources.map { ExternalModAssetsManager(it.path).also { it.load(null) } }
        val assets=PriorityAssetsManager(vanilla,framework,*mods.toTypedArray())
        try {
            IT.VERSION
            val rig=NativeSpriteTestRig(assets,worldSize=1);val session=rig.session
            ModRegistrationScope().use { scope ->
                scope.own(MekanismTransmitterModels.register("test:transmitter-models"))
                scope.own(MekanismTransmitterStates.register("test:transmitter-state"))
                scope.own(MekanismTileUpdates.register("test:transmitter-packets"))
                scope.own(MekanismCableModels.register("test:transmitter-cable"))
                scope.own(SessionContentBridge.register("test:transmitter-content",target.catalog.externalContent()) { it===session })
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                val names=names()
                assertEquals(names.size,22)
                val prepared=names.associateWith { name ->
                    val id=ResourceLocation.of("mekanism:$name")
                    val item=requireNotNull(rig.items.loadItem(ResourceLocation.of("mekanism:item/$name")))
                    assertNotNull(item.parts);assertTrue(item.hasGeometry)
                    if(name.endsWith("_universal_cable")) cableContinuity(item,assets,name.substringBefore('_'))
                    val prototype=requireNotNull(item.load(rig.gui.context.textures))
                    val block=requireNotNull(session.registries.block[id])
                    Triple(item,prototype,requireNotNull(rig.loader.block.loadState(block)))
                }
                rig.upload()
                val stack=ItemStack(requireNotNull(session.registries.item[ResourceLocation.of("minecraft:stone")]))
                val position=BlockPosition(0,4,0);val chunk=requireNotNull(session.world.chunks[position.chunkPosition])
                var totalItemFaces=0;var worldSelections=0;var coloredFaces=0
                for((name,value) in prepared) {
                    val id=ResourceLocation.of("mekanism:$name");val block=requireNotNull(session.registries.block[id])
                    val definition=requireNotNull(value.first.parts)
                    val itemFaces=Capture();value.second.bake().render(Vec3f.EMPTY,itemFaces,stack,null)
                    assertEquals(itemFaces.faces.size,definition.defaultQuads().size,"Lost item geometry: $id")
                    assertTrue(itemFaces.faces.isNotEmpty());assertEquals(itemFaces.faces.maxOf { it.tint and 255 },204,"Lost source Kd diffuse multiplier: $id");assertTrue(itemFaces.faces.none { it.texture.toString().contains("glass") })
                    totalItemFaces+=itemFaces.faces.size
                    value.third.bake(rig.gui.context,block)
                    val state=block.states.default;val render=requireNotNull(state.model)
                    assertTrue(render is VariantPartsBlockRender)
                    session.world[position]=null;session.world[position]=state
                    val entity=requireNotNull(chunk.applyBlockEntityData(position.inChunkPosition,emptyMap()))
                    val selection=entity as de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariantState
                    fun check(nbt: Map<String,Any>): Capture {
                        entity.updateNBT(nbt)
                        val capture=Capture();val props=WorldRenderProps(Vec3f.EMPTY,capture,null,arrayOfNulls(6),ByteArray(7) { -1 },ChunkMeshDetails.ALL,null)
                        val selected=selection.modelPartSelection()
                        assertEquals(selected.size,definition.groups.size,"State/schema mismatch: $id")
                        render.render(props,position,state,entity,null)
                        assertEquals(capture.faces.size,selected.indices.sumOf { definition.groups[it][selected[it]].size },"Wrong parts: $id")
                        worldSelections++
                        return capture
                    }
                    for(mask in 0..63) check(mapOf("connections" to mask,"acceptors" to 0))
                    for(side in 0..5) for(mode in 0..3) check(mapOf("connections" to 0,"acceptors" to (1 shl side),"connection" to IntArray(6) { mode }))
                    if(definition.groups.size==12) {
                        for(color in 0..17) {
                            val capture=check(mapOf("connections" to 12,"acceptors" to 0,"color" to color))
                            val glass=capture.faces.filter { it.texture.toString().contains("glass") }
                            assertTrue(glass.isNotEmpty());coloredFaces+=glass.size
                            assertTrue(glass.all { it.tint!=0 })
                            if(color==12) assertTrue(glass.all { (it.tint shr 16 and 255)>(it.tint shr 8 and 255) && (it.tint shr 16 and 255)>(it.tint and 255) })
                            if(color==15) assertTrue(glass.all { (it.tint shr 16 and 255)==(it.tint and 255) })
                        }
                        val prior=selection.modelPartSelection();val nbt=entity.toNbt()
                        expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(mapOf("connections" to 0,"color" to "bad")) }
                        assertTrue(selection.modelPartSelection().contentEquals(prior));assertEquals(entity.toNbt().keys,nbt.keys)
                        check(mapOf("connections" to 0));assertTrue(selection.modelPartSelection().drop(6).all { it==0 })
                        val update=de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer().apply {
                            writeLong(4L);writeByte(10);writeByte(1);writeShort(11);writeBareByteArray("connections".encodeToByteArray());writeByte(48)
                            writeByte(3);writeShort(5);writeBareByteArray("color".encodeToByteArray());writeInt(12);writeByte(0)
                        }.toArray()
                        assertTrue(de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,update))
                        assertTrue(selection.modelPartSelection().drop(6).all { it>0 })
                        assertEquals((entity as de.bixilon.minosoft.gui.rendering.models.block.element.ModelTintState).modelTints()[1].rgb,0xff383c)
                    }
                }
                println("MEKANISM_TRANSMITTER_NATIVE items=22 item_faces=$totalItemFaces selections=$worldSelections colored_glass_faces=$coloredFaces original_png=true post_upload=true")
            }
            for(name in names().filterNot { it.endsWith("universal_cable") }) assertFalse(ContentBlockEntities.contains(ResourceLocation.of("mekanism:$name")))
        } finally { mods.forEach { it.unload() };framework.unload();vanilla.unload() }
    }
    @Test fun `normalization rejects unknown source geometry materials and malformed loader fields`() {
        val empty=de.bixilon.minosoft.assets.MemoryAssetsManager()
        val raw=mapOf<String,Any>("loader" to "mekanism:transmitter","model" to "mekanism:models/block/transmitter_small.obj.mek","flip_v" to true)
        expectThrows(IllegalArgumentException::class.java) { MekanismTransmitterModels.normalize(empty,raw+mapOf("unknown" to true)) }
        expectThrows(IllegalArgumentException::class.java) { MekanismTransmitterModels.normalize(empty,raw+mapOf("model" to "test:other.obj")) }
        expectThrows(IllegalArgumentException::class.java) { MekanismTransmitterModels.normalize(empty,raw+mapOf("flip_v" to "true")) }
        empty.push(ResourceLocation.of("mekanism:models/block/transmitter_small.mtl"),"newmtl Test\nunsupported 1\n")
        expectThrows(IllegalArgumentException::class.java) { MekanismTransmitterModels.normalize(empty,raw) }
        empty.push(ResourceLocation.of("mekanism:models/block/transmitter_small.mtl"),"newmtl Test\nmap_Kd #side\n")
        empty.push(ResourceLocation.of("mekanism:models/block/transmitter_small.obj.mek")," ".repeat(65_537))
        expectThrows(IllegalArgumentException::class.java) { MekanismTransmitterModels.normalize(empty,raw) }
        val quad=ModelQuad(listOf(ModelQuad.Vertex(0f,0f,0f,0f,0f,0f,0f,1f),ModelQuad.Vertex(1f,0f,0f,1f,0f,0f,0f,1f),
            ModelQuad.Vertex(1f,1f,0f,1f,1f,0f,0f,1f),ModelQuad.Vertex(0f,1f,0f,0f,1f,0f,0f,1f)),"test:material",de.bixilon.minosoft.data.direction.Directions.SOUTH,tintIndex=1)
        assertEquals(ModelQuad.read(listOf(quad.json())).single().tintIndex,1)
        expectThrows(IllegalArgumentException::class.java) { ModelQuad.read(listOf(quad.json()+mapOf("tintindex" to 256))) }
        expectThrows(IllegalArgumentException::class.java) { ModelQuad.read(listOf(quad.json()+mapOf("tintindex" to 1.5))) }
    }
    private fun cableContinuity(item: de.bixilon.minosoft.gui.rendering.models.item.ItemModel,assets: de.bixilon.minosoft.assets.AssetsManager,tier: String) {
        val legacy=assets[MekanismCableGeometry.asset].use { MekanismCableGeometry.parse(it.readNBytes(65_537)) }
        val parts=requireNotNull(item.parts)
        for(side in 0..5) for(mode in 0..5) {
            val expected=legacy.part(side,mode,tier);val actual=parts.groups[side][mode]
            assertEquals(actual.size,expected.size)
            for(index in actual.indices) {
                val quad=actual[index];val old=expected[index]
                for(corner in 0..3) {
                    val p=old.positions[corner];val v=quad.vertices[corner]
                    assertEquals(v.x,p.x,.00001f);assertEquals(v.y,p.y,.00001f);assertEquals(v.z,p.z,.00001f)
                    assertEquals(v.u,old.uv[corner].x,.00001f);assertEquals(v.v,old.uv[corner].y,.00001f)
                }
                var texture=quad.texture
                repeat(16) { if(texture.startsWith('#')) texture=requireNotNull(item.textures?.get(texture.substring(1))).toString() }
                assertEquals(texture,"${old.texture.namespace}:textures/${old.texture.path}.png")
            }
        }
    }
    private fun names()=listOf("universal_cable","mechanical_pipe","pressurized_tube","logistical_transporter","thermodynamic_conductor")
        .flatMap { kind -> listOf("basic","advanced","elite","ultimate").map { "${it}_$kind" } }+listOf("restrictive_transporter","diversion_transporter")
    private data class Face(val texture: ShaderTexture,val tint: Int)
    private class Capture : BlockVertexConsumer {
        val faces=mutableListOf<Face>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) { faces+=Face(texture,tint.rgb) }
    }
}
