/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.container.TestItem1
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.AlphaLayersItemRender
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile
import javax.imageio.ImageIO

class MekanismGlassGearModelsIntegrationTest {
    @Test
    fun `pinned glass Java gear normalizes to native faces with source displays and owned teardown`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact prepared NeoForge pack"))
        val source = NeoForgePackPreflight.inspect(root).sources.single { it.artifact.mods.single().id == "mekanism" }
        IT.VERSION
        val gui = GuiRenderTestUtil.create()
        val session = createSession(version="1.20.4")
        val loader = createLoader()
        gui.context::session.forceSet(session)
        gui.context::models.forceSet(loader)
        val expected = mapOf(
            "scuba_mask" to Triple("scuba_set",Vec2f(128f,64f),169),
            "jetpack" to Triple("jetpack",Vec2f(128f,64f),118),
            "jetpack_armored" to Triple("jetpack",Vec2f(128f,64f),166),
        )
        val names = expected.keys
        ZipFile(source.path.toFile()).use { zip ->
            val assets = loader.createAssets(names.associate { name ->
                "mekanism:item/$name" to zip.getInputStream(zip.getEntry("assets/mekanism/models/item/$name.json")).use { it.readBytes().decodeToString() }
            })
            session::assets.forceSet(assets.box())
            loader::context.forceSet(gui.context)
            val sourceLoader = ItemLoader(loader)
            val models = names.associateWith { name -> requireNotNull(sourceLoader.loadItem(ResourceLocation.of("mekanism:item/$name"))) }
            assertEquals(models.getValue("jetpack_armored").display,models.getValue("jetpack").display,"Original parent display inheritance")
            assertTrue(models.values.all { it.builtinEntity && it.display?.get(DisplayPositions.GUI)!=null })
            val occupied = ResourceLocation.of("mekanism:jetpack")
            ItemModelContributions.register("test:occupied",occupied) { _, _ -> null }.use {
                expectThrows(IllegalArgumentException::class.java) { MekanismGlassGearModels.register("test:partial-failure") }
                assertNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:scuba_mask"),gui.context,models.getValue("scuba_mask")),"Failed registration rolls back its earlier item")
                expectThrows(IllegalArgumentException::class.java) { ItemModelContributions.register("test:still-occupied",occupied) { _, _ -> null } }
            }
            repeat(2) {
                MekanismGlassGearModels.register("test:gear").use {
                    expectThrows(IllegalArgumentException::class.java) { MekanismGlassGearModels.register("test:duplicate") }
                    for ((name,definition) in expected) {
                        val id = ResourceLocation.of("mekanism:$name")
                        assertNull(ItemModelContributions.prepare(id,gui.context,ItemModel(textures=null,elements=emptyList(),builtinEntity=true)),"Explicit resource replacements retain priority")
                        val item = models.getValue(name)
                        val contribution = requireNotNull(ItemModelContributions.prepare(id,gui.context,item))
                        assertFalse(contribution.complete,"Equipped armor, foil and exact lighting remain separate")
                        gui.context.textures.prepareDummyTextures()
                        val render = contribution.prototype.bake()
                        assertFalse(render.isFlat(ItemStack(TestItem1)))
                        val colors = mutableListOf<RGBAColor>()
                        val consumer = object : de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer {
                            override fun addQuad(offset: de.bixilon.kmath.vec.vec3.f.Vec3f, positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: de.bixilon.minosoft.data.text.formatting.color.RGBColor, ao: IntArray) { colors += tint.rgba() }
                            override fun addQuad(offset: de.bixilon.kmath.vec.vec3.f.Vec3f, positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray) {
                                assertTrue(positions.all(Float::isFinite)); colors += tint
                            }
                        }
                        render.render(de.bixilon.kmath.vec.vec3.f.Vec3f.EMPTY,consumer,ItemStack(TestItem1),null)
                        assertEquals(colors.size,definition.third)
                        for (invalid in listOf(Float.NaN,Float.POSITIVE_INFINITY,-.1f,1.1f)) expectThrows(IllegalArgumentException::class.java) { AlphaLayersItemRender.Layer(render,invalid) }
                        expectThrows(IllegalArgumentException::class.java) { AlphaLayersItemRender(render,List(33) { AlphaLayersItemRender.Layer(render,.5f) }) }
                        val alpha = if (name=="scuba_mask") 76 else 51
                        val glassFaces = if (name=="scuba_mask") 36 else 4
                        assertEquals(colors.count { it.alpha==alpha },glassFaces)
                        assertEquals(colors.count { it.alpha==255 },definition.third-glassFaces)
                        val mesh = de.bixilon.minosoft.gui.rendering.entities.feature.block.BlockMeshBuilder(gui.context)
                        try {
                            render.render(de.bixilon.kmath.vec.vec3.f.Vec3f.EMPTY,mesh,ItemStack(TestItem1),null)
                            val packed = (0 until mesh.data.size/15).map { mesh.data[it*15+5].toRawBits() and 255 }
                            assertTrue(packed.any { it==alpha },"GPU vertex storage retains the glass alpha byte")
                            assertTrue(packed.any { it==255 },"Legacy RGB faces retain opaque alpha")
                        } finally { mesh.drop() }

                        for (position in DisplayPositions.values()) assertEquals(render.getDisplay(position),item.display?.get(position))
                        val texture = zip.getEntry("assets/mekanism/render/${definition.first}.png")
                        assertNotNull(texture,"Use the source render/ resource, not textures/render/")
                        val image = zip.getInputStream(texture).use(ImageIO::read)
                        val imageScale = 1
                        assertEquals(image.width,definition.second.x.toInt()*imageScale)
                        assertEquals(image.height,definition.second.y.toInt()*imageScale)
                        val projected = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                            var count = 0
                            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
                                assertTrue(positions.all(Float::isFinite)); assertTrue(tint.alpha==255 || tint.alpha==alpha); count++
                            }
                        }
                        render.render(gui,Vec2f.EMPTY,projected,null,Vec2f(64f),ItemStack(TestItem1),null)
                        assertEquals(projected.count,definition.third)
                    }
                }
                for (name in names) assertNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:$name"),gui.context,models.getValue(name)))
            }
        }
    }
}
