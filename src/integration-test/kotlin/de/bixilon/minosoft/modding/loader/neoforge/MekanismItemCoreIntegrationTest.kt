/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.assets.util.InputStreamUtil.readJsonObject
import de.bixilon.minosoft.data.container.TestItem1
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.item.AnimatedPartsItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile

class MekanismItemCoreIntegrationTest {
    @Test
    fun `all tier item cores use source geometry sampled charge alpha and native animation`() {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned two-module pack"))
        val source=NeoForgePackPreflight.inspect(root).sources.single { it.artifact.mods.single().id=="mekanism" }
        IT.VERSION
        val gui=GuiRenderTestUtil.create();val session=createSession(version="1.20.4");val loader=createLoader()
        gui.context::session.forceSet(session);gui.context::models.forceSet(loader)
        val tiers=listOf("basic","advanced","elite","ultimate","creative")
        val capacities=listOf("40000000000","160000000000","640000000000","2560000000000","184467440737095516159999").map(String::toBigInteger)
        var synchronized=false
        ZipFile(source.path.toFile()).use { zip ->
            assertNotNull(zip.getEntry("assets/mekanism/render/energy_core.png"))
            val names=listOf("block/energy_cube/base")+tiers.map { "block/energy_cube/$it" }+tiers.map { "item/${it}_energy_cube" }
            val assets=loader.createAssets(names.associate { name -> "mekanism:$name" to zip.getInputStream(zip.getEntry("assets/mekanism/models/$name.json")).use { it.readBytes().decodeToString() } }+("minecraft:block/block" to "{}"))
            session::assets.forceSet(assets.box())
            MekanismEnergyCubeModels.register("test:item-cores") { owner,tier -> assertSame(owner,session);if(synchronized) capacities[tiers.indexOf(tier)] else null }.use {
                for ((index,tier) in tiers.withIndex()) {
                    val item=ItemModel.deserialize(ItemModel(textures=null,builtinEntity=true),assets[ResourceLocation.of("mekanism:models/item/${tier}_energy_cube.json")].readJsonObject())
                    val contribution=requireNotNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:${tier}_energy_cube"),gui.context,item))
                    gui.context.textures.prepareDummyTextures()
                    val model=contribution.prototype.bake() as AnimatedPartsItemRender
                    assertFalse(contribution.complete,"Custom color atlases and exact lighting remain partial")
                    val half=charged(capacities[index].divide(2.toBigInteger()))
                    val full=charged(capacities[index])
                    val coreTexture=gui.context.textures.static.create(MekanismEnergyCore.texture)
                    fun collect(stack: ItemStack): Recording = Recording().also { model.render(Vec3f.EMPTY,it,stack,null) }
                    synchronized=false
                    assertEquals(collect(full).quads.count { it.texture===coreTexture },0,"No configured capacity means no invented core opacity")
                    synchronized=true
                    val empty=ItemStack(TestItem1)
                    assertFalse(model.animates(empty))
                    assertTrue(model.animates(full))
                    assertEquals(collect(empty).quads.size,222)
                    for ((stack,alpha) in listOf(half to 127,full to 255)) {
                        val draw=collect(stack)
                        assertEquals(draw.quads.size,228)
                        val core=draw.quads.filter { it.texture===coreTexture }
                        assertEquals(core.size,6)
                        assertTrue(core.all { it.tint==MekanismEnergyCore.color(tier,if(alpha==127) .5f else 1f) && it.light==0xff })
                        assertTrue(core.all { q -> q.positions.all { it.isFinite() && it in 0f..1f } })
                        val projected=object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                            var cores=0
                            override fun addQuad(positions: FloatArray,uv: PackedUVArray,texture: ShaderTexture,tint: RGBAColor,options: GUIVertexOptions?) {
                                if(texture===coreTexture) { cores++;assertEquals(tint.alpha,alpha);assertTrue(positions.all(Float::isFinite)) }
                            }
                        }
                        model.render(gui,Vec2f.EMPTY,projected,null,Vec2f(64f),stack,null)
                        assertEquals(projected.cores,6)
                    }
                    val malformed=ItemStack(TestItem1,nbt=NbtProperty(mapOf("neoforge:attachments" to mapOf("mekanism:energy_containers" to "invalid"))))
                    assertFalse(model.animates(malformed))
                    assertEquals(collect(malformed).quads.size,222,"Malformed energy keeps the shell")
                }
            }
        }
    }

    private fun charged(value: java.math.BigInteger) = ItemStack(TestItem1,nbt=NbtProperty(mapOf("neoforge:attachments" to
        mapOf("mekanism:energy_containers" to listOf(mapOf("Container" to 0,"stored" to value.toBigDecimal(4).toPlainString()))))))
    private data class Quad(val texture: ShaderTexture,val tint: RGBAColor,val light: Int,val positions: FloatArray)
    private class Recording : BlockVertexConsumer {
        val quads=mutableListOf<Quad>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) =
            addQuad(offset,positions,uv,texture,light,tint.rgba(),ao)
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBAColor,ao: IntArray) {
            quads+=Quad(texture,tint,light,positions.copyOf())
        }
    }
}
