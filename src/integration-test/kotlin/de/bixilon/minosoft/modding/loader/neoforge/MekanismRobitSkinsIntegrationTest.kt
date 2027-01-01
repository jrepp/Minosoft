/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.SelectedItemRender
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.SyncedRegistryDataHandlers
import de.bixilon.minosoft.protocol.packets.s2c.configuration.RegistriesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

class MekanismRobitSkinsIntegrationTest {
    private fun source()=NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact pack"))).sources.single {it.artifact.mods.single().id=="mekanism"}.path
    private fun packet(session: de.bixilon.minosoft.protocol.network.session.play.PlaySession): RegistriesS2CP {
        val root=Path.of(System.getenv("MINOSOFT_ROBIT_SKIN_FIXTURES") ?: throw SkipException("Set original registry fixture"))
        val receipt=ModelData.read(Files.newInputStream(root.resolve("manifest.json")))["robitRegistries"] as Map<*,*>
        val path=root.resolve("robit-original-registry-data.bin");require(Files.size(path)<=1048576)
        val raw=Files.readAllBytes(path);assertEquals(raw.size,(receipt["bytes"] as Number).toInt())
        assertEquals(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(raw)),receipt["sha256"])
        return RegistriesS2CP(PlayInByteBuffer(raw,session))
    }
    private fun stack(item: de.bixilon.minosoft.data.registries.item.items.Item,name: String)=ItemStack(item,nbt=NbtProperty(mapOf("neoforge:attachments" to mapOf("mekanism:robit_skin" to name))))
    @Test fun `original configuration registry reaches owned source consumer while ordinary registry loading remains available`() {
        IT.VERSION;val session=createSession(version="1.20.4");val original=packet(session);val raw=requireNotNull(original.registries)[MekanismRobitSkins.REGISTRY.toString()]!!
        MekanismRobitSkins.prepare(source()).use { skins ->
            assertEquals(skins.declarations.size,13);assertEquals(skins.variants.size,13)
            val lease=skins.register("test:robit-registry")
            try {
                expectThrows(IllegalArgumentException::class.java) {skins.register("test:duplicate-registry")}
                original.handle(session)
                for((name,definition) in skins.declarations)assertEquals(skins.select(session,mapOf("neoforge:attachments" to mapOf("mekanism:robit_skin" to name.toString()))),skins.variants.indexOf(definition))
                assertTrue(session.registries.dimension.size>0)
                assertFalse(SyncedRegistryDataHandlers.handle(session,ResourceLocation.of("test:unclaimed"),raw))
            } finally {lease.close()}
            assertFalse(SyncedRegistryDataHandlers.handle(session,MekanismRobitSkins.REGISTRY,raw))
        }
    }
    @Test fun `skin registry replacement is atomic session isolated bounded and permits prepared aliases with source default fallback`() {
        IT.VERSION;val a=createSession(version="1.20.4");val b=createSession(version="1.20.4")
        val raw=requireNotNull(packet(a).registries)[MekanismRobitSkins.REGISTRY.toString()] as Map<*,*>
        val original=raw["value"] as List<*>
        MekanismRobitSkins.prepare(source()).use { skins -> skins.register("test:robit-update").use {
            assertTrue(SyncedRegistryDataHandlers.handle(a,MekanismRobitSkins.REGISTRY,raw))
            fun select(session: de.bixilon.minosoft.protocol.network.session.play.PlaySession,name: String)=skins.select(session,mapOf("neoforge:attachments" to mapOf("mekanism:robit_skin" to name)))
            val allay=skins.variants.indexOf(skins.declarations.getValue(ResourceLocation.of("mekanism:allay")))
            assertEquals(select(a,"mekanism:allay"),allay);assertEquals(select(b,"mekanism:allay"),0)
            val record=mapOf("name" to "test:alias","id" to 50,"element" to mapOf("textures" to listOf("mekanism:allay"),"customModel" to "mekanism:item/robit_allay"))
            assertTrue(SyncedRegistryDataHandlers.handle(a,MekanismRobitSkins.REGISTRY,mapOf("type" to MekanismRobitSkins.REGISTRY.toString(),"value" to original+record)))
            assertEquals(select(a,"test:alias"),allay);assertEquals(select(a,"test:unknown"),0)
            val invalid=listOf(
                original+record+record,
                original+mapOf("name" to "test:bad","id" to 51,"element" to mapOf("textures" to listOf("test:unprepared"))),
                original+mapOf("name" to "test:bad","id" to 51,"element" to mapOf("textures" to List(65){"mekanism:robit"})),
                List(129){record},
            )
            for(values in invalid) {
                expectThrows(IllegalArgumentException::class.java) {SyncedRegistryDataHandlers.handle(a,MekanismRobitSkins.REGISTRY,mapOf("type" to MekanismRobitSkins.REGISTRY.toString(),"value" to values))}
                assertEquals(select(a,"test:alias"),allay)
            }
            assertEquals(skins.select(a,mapOf("neoforge:attachments" to listOf(1))),0)
            for(value in listOf("test:../escape","invalid",12))expectThrows(IllegalArgumentException::class.java) {MekanismRobitSkins.readStack(mapOf("neoforge:attachments" to mapOf("mekanism:robit_skin" to value)))}
        }}
    }
    @Test fun `all thirteen original skins bind native materials Allay geometry emissive eyes and source displays without missing textures`() {
        IT.VERSION;val path=source();val assets=MemoryAssetsManager()
        ZipFile(path.toFile()).use { zip ->
            for(name in listOf("robit","robit_allay"))assets.push(ResourceLocation.of("mekanism:models/item/$name.json"),zip.getInputStream(zip.getEntry("assets/mekanism/models/item/$name.json")).use {it.readBytes()})
            MekanismRobitSkins.prepare(path).use { skins ->
                for(definition in skins.variants) {
                    val name="assets/${definition.texture.namespace}/textures/entity/robit/${definition.texture.path}.png"
                    assets.push(ResourceLocation.of("${definition.texture.namespace}:textures/entity/robit/${definition.texture.path}.png"),zip.getInputStream(zip.getEntry(name)).use {it.readBytes()})
                }
                val rig=NativeSpriteTestRig(assets);rig.loader::item.forceSet(rig.items)
                skins.register("test:robit-material-state").use { MekanismRobitModels.register("test:robit-models",skins).use { NeoForgeElementLighting.register("test:robit-lighting").use {
                    packet(rig.session).handle(rig.session)
                    val model=requireNotNull(rig.items.loadItem(MekanismRobitSkins.MODEL));assertEquals(model.contribution,MekanismRobitModels.CONTRIBUTION)
                    val contribution=requireNotNull(ItemModelContributions.prepare(requireNotNull(model.contribution),rig.gui.context,model));assertTrue(contribution.complete)
                    rig.upload();val render=contribution.prototype.bake();assertTrue(render is SelectedItemRender)
                    val item=requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")])
                    for((name,definition) in skins.declarations) {
                        val selected=stack(item,name.toString());val capture=Capture();render.render(Vec3f.EMPTY,capture,selected,null)
                        val raw=zip.getInputStream(zip.getEntry("assets/mekanism/models/${definition.model.path}.json")).use(ModelData::read)
                        val elements=raw["elements"] as List<*>;val faces=elements.sumOf {((it as Map<*,*>)["faces"] as Map<*,*>).size}
                        val emissive=elements.sumOf { val element=it as Map<*,*>;val elementLight=element["neoforge_data"] as? Map<*,*>
                            (element["faces"] as Map<*,*>).values.count { face -> val lighting=(face as Map<*,*>)["neoforge_data"] as? Map<*,*> ?: elementLight
                                lighting?.get("block_light")==15 && lighting["sky_light"]==15 } }
                        assertEquals(capture.textures.size,faces);assertEquals(capture.light.count {it==255},emissive)
                        val texture=rig.gui.context.textures.static[ResourceLocation.of("${definition.texture.namespace}:textures/entity/robit/${definition.texture.path}.png")]
                        assertTrue(capture.textures.all {it===texture},name.toString());assertFalse(render.isFlat(selected))
                        for(position in DisplayPositions.values())assertEquals(render.getDisplay(position,selected),model.display?.get(position))
                    }
                    val replacement=ItemModel(textures=mapOf("robit" to "test:custom"),elements=model.elements,contribution=MekanismRobitModels.CONTRIBUTION)
                    assertNull(ItemModelContributions.prepare(MekanismRobitModels.CONTRIBUTION,rig.gui.context,replacement))
                }}}
                assertFalse(ItemModelContributions.contains(MekanismRobitModels.CONTRIBUTION))
            }
        }
    }
    @Test fun `native contribution declarations inherit validate and leave ordinary replacement models unclaimed`() {
        val parent=ItemModel.deserialize(null,mapOf("minosoft:contribution" to "test:prepared","textures" to emptyMap<String,String>()))
        assertEquals(ItemModel.deserialize(parent,emptyMap()).contribution,ResourceLocation.of("test:prepared"))
        assertNull(ItemModel.deserialize(null,mapOf("elements" to emptyList<Any>())).contribution)
        for(value in listOf("test:../escape","invalid",3))expectThrows(IllegalArgumentException::class.java) {ItemModel.deserialize(null,mapOf("minosoft:contribution" to value))}
    }
    @Test fun `prepared selection copies alternatives forwards context hints and rejects invalid choices before drawing`() {
        IT.VERSION;val rig=NativeSpriteTestRig(MemoryAssetsManager());val stack=ItemStack(requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")]))
        val calls=mutableListOf<Int>();var selected=0
        fun alternative(index: Int)=object : de.bixilon.minosoft.gui.rendering.models.item.ItemRender {
            override fun isFlat(stack: ItemStack)=index==1
            override fun isSprite(stack: ItemStack)=index==0
            override fun getDisplay(position: DisplayPositions,stack: ItemStack?)=de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay(scale=Vec3f(index+1f))
            override fun render(gui: de.bixilon.minosoft.gui.rendering.gui.GUIRenderer,offset: Vec2f,consumer: de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer,options: de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions?,size: Vec2f,stack: ItemStack,tints: de.bixilon.minosoft.data.text.formatting.color.RGBArray?) {calls+=index}
            override fun render(offset: Vec3f,consumer: BlockVertexConsumer,stack: ItemStack,tints: de.bixilon.minosoft.data.text.formatting.color.RGBArray?){calls+=index}
        }
        val alternatives=mutableListOf(alternative(0),alternative(1));val render=SelectedItemRender(alternatives){selected};alternatives.clear()
        render.render(Vec3f.EMPTY,Capture(),stack,null);assertTrue(render.isSprite(stack));assertFalse(render.isFlat(stack))
        selected=1;render.render(rig.gui,Vec2f.EMPTY,de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer(),null,Vec2f(32f),stack,null)
        assertEquals(calls,listOf(0,1));assertTrue(render.isFlat(stack));assertFalse(render.isSprite(stack));assertEquals(render.getDisplay(DisplayPositions.GUI,stack)?.scale,Vec3f(2f))
        selected=2;expectThrows(IllegalArgumentException::class.java){render.render(Vec3f.EMPTY,Capture(),stack,null)};assertEquals(calls,listOf(0,1))
        expectThrows(IllegalArgumentException::class.java){SelectedItemRender(emptyList()){0}}
        expectThrows(IllegalArgumentException::class.java){SelectedItemRender(List(257){alternative(0)}){0}}
    }
    private class Capture : BlockVertexConsumer {
        val textures=mutableListOf<ShaderTexture>();val light=mutableListOf<Int>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray)=addQuad(offset,positions,uv,texture,light,tint.rgba(),ao)
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBAColor,ao: IntArray){textures+=texture;this.light+=light;assertTrue(positions.all(Float::isFinite))}
    }
}
