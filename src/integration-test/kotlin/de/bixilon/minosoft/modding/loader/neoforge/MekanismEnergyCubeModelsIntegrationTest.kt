/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.assets.util.InputStreamUtil.readJsonObject
import de.bixilon.minosoft.data.container.TestItem1
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.VariantPartsItemRender
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile

class MekanismEnergyCubeModelsIntegrationTest {
    @Test
    fun `pinned cube custom groups retain source frame ports leds and owned lifecycle`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact prepared NeoForge pack"))
        val source = NeoForgePackPreflight.inspect(root).sources.single { it.artifact.mods.single().id == "mekanism" }
        IT.VERSION
        val gui = GuiRenderTestUtil.create()
        val session = createSession(version = "1.20.4")
        val loader = createLoader()
        gui.context::session.forceSet(session)
        gui.context::models.forceSet(loader)
        val tiers = listOf("basic", "advanced", "elite", "ultimate", "creative")
        ZipFile(source.path.toFile()).use { zip ->
            val names = listOf("block/energy_cube/base") + tiers.map { "block/energy_cube/$it" } + tiers.map { "item/${it}_energy_cube" }
            val assets = loader.createAssets(names.associate { name ->
                "mekanism:$name" to zip.getInputStream(zip.getEntry("assets/mekanism/models/$name.json")).use { it.readBytes().decodeToString() }
            } + ("minecraft:block/block" to "{}"))
            session::assets.forceSet(assets.box())
            val models = tiers.map { tier -> ItemModel.deserialize(ItemModel(textures = null, builtinEntity = true),
                assets[ResourceLocation.of("mekanism:models/item/${tier}_energy_cube.json")].readJsonObject()) }
            val id = ResourceLocation.of("mekanism:basic_energy_cube")
            assertNull(ItemModelContributions.prepare(id, gui.context, models[0]))
            repeat(2) {
                MekanismEnergyCubeModels.register("test:energy-cubes").use {
                    expectThrows(IllegalArgumentException::class.java) { MekanismEnergyCubeModels.register("test:duplicate") }
                    assertNull(ItemModelContributions.prepare(id, gui.context, ItemModel(textures = emptyMap())))
                    for ((index, tier) in tiers.withIndex()) {
                        val contribution = requireNotNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:${tier}_energy_cube"), gui.context, models[index]))
                        assertFalse(contribution.complete, "Charged core remains unavailable")
                        gui.context.textures.prepareDummyTextures()
                        val render = contribution.prototype.bake()
                        assertTrue(render is VariantPartsItemRender)
                        assertFalse(render.isFlat(ItemStack(TestItem1)))
                        for (selection in listOf(intArrayOf(), intArrayOf(-1), intArrayOf(1))) {
                            val invalid = VariantPartsItemRender(render, listOf(listOf(render))) { selection }
                            val rejected = RecordingConsumer()
                            expectThrows(IllegalArgumentException::class.java) { invalid.render(Vec3f.EMPTY, rejected, ItemStack(TestItem1), null) }
                            assertEquals(rejected.quads.size, 0, "Invalid variant must not emit partial geometry")
                        }
                        val projected = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                            var count = 0
                            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) { count++ }
                        }
                        render.render(gui, Vec2f.EMPTY, projected, null, Vec2f(64f), ItemStack(TestItem1), null)
                        assertEquals(projected.count, 222)
                        val normal = RecordingConsumer()
                        render.render(Vec3f.EMPTY, normal, ItemStack(TestItem1), null)
                        val inactive = RecordingConsumer()
                        render.render(Vec3f.EMPTY, inactive, configured(IntArray(6)), null)
                        val inputs = RecordingConsumer()
                        render.render(Vec3f.EMPTY, inputs, configured(IntArray(6) { 1 }), null)
                        val outputs = RecordingConsumer()
                        render.render(Vec3f.EMPTY, outputs, configured(IntArray(6) { 4 }), null)
                        assertEquals(normal.quads.size, 222, "$tier original frame and six complete ports")
                        assertEquals(inactive.quads.size, 156, "$tier ports disappear for NONE sides")
                        assertEquals(inputs.quads.size, 222)
                        assertEquals(outputs.quads.size, 222)
                        val ledTexture = gui.context.textures.static.create(ResourceLocation.of("mekanism:textures/block/models/leds.png"))
                        val inputLeds = inputs.quads.filter { it.first === ledTexture }.flatMap { it.second }
                        val outputLeds = outputs.quads.filter { it.first === ledTexture }.flatMap { it.second }
                        assertEquals(inputLeds.size, 240)
                        for (vertex in inputLeds.indices) assertEquals(inputLeds[vertex] - outputLeds[vertex], 0.125f, 0.0003f)
                    }
                }
                assertNull(ItemModelContributions.prepare(id, gui.context, models[0]))
            }
        }
    }

    private fun configured(data: IntArray): ItemStack = ItemStack(TestItem1,
        nbt = NbtProperty(mapOf("neoforge:attachments" to mapOf("mekanism:side_config" to mapOf("config0" to data)))))

    private class RecordingConsumer : BlockVertexConsumer {
        val quads = mutableListOf<Pair<ShaderTexture, List<Float>>>()
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            quads += texture to (0..3).map { uv[it].u }
        }
    }
}
