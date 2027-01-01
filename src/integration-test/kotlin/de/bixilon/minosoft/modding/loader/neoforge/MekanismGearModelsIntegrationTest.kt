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
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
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

class MekanismGearModelsIntegrationTest {
    @Test
    fun `pinned opaque Java gear normalizes to native faces with source displays and owned teardown`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact prepared NeoForge pack"))
        val source = NeoForgePackPreflight.inspect(root).sources.single { it.artifact.mods.single().id == "mekanism" }
        IT.VERSION
        val gui = GuiRenderTestUtil.create()
        val session = createSession(version="1.20.4")
        val loader = createLoader()
        gui.context::session.forceSet(session)
        gui.context::models.forceSet(loader)
        val expected = mapOf(
            "scuba_tank" to Triple("scuba_set",Vec2f(128f,64f),54),
            "free_runners" to Triple("free_runners",Vec2f(64f,32f),36),
            "free_runners_armored" to Triple("free_runners",Vec2f(64f,32f),132),
            "flamethrower" to Triple("flamethrower",Vec2f(64f,64f),138),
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
            assertEquals(models.getValue("free_runners_armored").display,models.getValue("free_runners").display,"Original parent display inheritance")
            assertTrue(models.values.all { it.builtinEntity && it.display?.get(DisplayPositions.GUI)!=null })
            val occupied = ResourceLocation.of("mekanism:free_runners")
            ItemModelContributions.register("test:occupied",occupied) { _, _ -> null }.use {
                expectThrows(IllegalArgumentException::class.java) { MekanismGearModels.register("test:partial-failure") }
                assertNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:scuba_tank"),gui.context,models.getValue("scuba_tank")),"Failed registration rolls back its earlier item")
                expectThrows(IllegalArgumentException::class.java) { ItemModelContributions.register("test:still-occupied",occupied) { _, _ -> null } }
            }
            repeat(2) {
                MekanismGearModels.register("test:gear").use {
                    expectThrows(IllegalArgumentException::class.java) { MekanismGearModels.register("test:duplicate") }
                    for ((name,definition) in expected) {
                        val id = ResourceLocation.of("mekanism:$name")
                        assertNull(ItemModelContributions.prepare(id,gui.context,ItemModel(textures=null,elements=emptyList(),builtinEntity=true)),"Explicit resource replacements retain priority")
                        val item = models.getValue(name)
                        val contribution = requireNotNull(ItemModelContributions.prepare(id,gui.context,item))
                        assertFalse(contribution.complete,"Equipped armor, foil and exact lighting remain separate")
                        gui.context.textures.prepareDummyTextures()
                        val render = contribution.prototype.bake() as BakedModel
                        assertFalse(render.isFlat(ItemStack(TestItem1)))
                        val faces = render.faces.flatMap { it.toList() }
                        assertEquals(faces.size,definition.third)
                        assertTrue(faces.all { it.cullFace==null && !it.ambientOcclusion && it.positions.all(Float::isFinite) })
                        assertTrue(render.properties.all { it==null })
                        for (position in DisplayPositions.values()) assertEquals(render.getDisplay(position),item.display?.get(position))
                        val texture = zip.getEntry("assets/mekanism/render/${definition.first}.png")
                        assertNotNull(texture,"Use the source render/ resource, not textures/render/")
                        val image = zip.getInputStream(texture).use(ImageIO::read)
                        // Source flamethrower PNG is 2x its LayerDefinition net; UVs remain normalized to 64.
                        val imageScale = if (name=="flamethrower") 2 else 1
                        assertEquals(image.width,definition.second.x.toInt()*imageScale)
                        assertEquals(image.height,definition.second.y.toInt()*imageScale)
                        val projected = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                            var count = 0
                            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
                                assertTrue(positions.all(Float::isFinite)); count++
                            }
                        }
                        render.render(gui,Vec2f.EMPTY,projected,null,Vec2f(64f),ItemStack(TestItem1),null)
                        assertEquals(projected.count,faces.size)
                    }
                }
                for (name in names) assertNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:$name"),gui.context,models.getValue(name)))
            }
        }
    }
}
