/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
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
import de.bixilon.minosoft.gui.rendering.models.item.TintedItemRender
import de.bixilon.minosoft.gui.rendering.models.item.ContainedCuboidItemRender
import de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT

class MekanismFluidTankModelsIntegrationTest {
    @Test
    fun `pinned tank shells bake original geometry and transforms with owned partial contributions`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")
            ?: throw SkipException("Set MINOSOFT_NEOFORGE_GENERATORS_PACK to the exact prepared pack"))
        val source = NeoForgePackPreflight.inspect(root).sources.single { it.artifact.mods.single().id == "mekanism" }
        val loader = createLoader()
        val gui = GuiRenderTestUtil.create()
        IT.VERSION
        val session = createSession(version = "1.20.4")
        gui.context::session.forceSet(session)
        gui.context::models.forceSet(loader)
        val tiers = listOf("basic", "advanced", "elite", "ultimate", "creative")
        val northColors = listOf(0x4ccc93, 0xcc6654, 0x3cc6cc, 0xc56ccc, 0x464646)
        ZipFile(source.path.toFile()).use { zip ->
            val names = listOf("block/fluid_tank", "block/fluid_tank_base") + tiers.map { "item/${it}_fluid_tank" }
            val assets = loader.createAssets(names.associate { name ->
                "mekanism:$name" to zip.getInputStream(zip.getEntry("assets/mekanism/models/$name.json")).use { it.readBytes().decodeToString() }
            })
            val models = tiers.map { tier ->
                ItemModel.deserialize(ItemModel(textures = null, builtinEntity = true),
                    assets[ResourceLocation.of("mekanism:models/item/${tier}_fluid_tank.json")].readJsonObject())
            }
            val id = ResourceLocation.of("mekanism:basic_fluid_tank")
            assertNull(ItemModelContributions.prepare(id, gui.context, models.first()))
            repeat(2) {
                MekanismFluidTankModels.register("test:tank-shells").use {
                    expectThrows(IllegalArgumentException::class.java) { MekanismFluidTankModels.register("test:duplicate") }
                    assertNull(ItemModelContributions.prepare(id, gui.context, ItemModel(textures = emptyMap())))
                    for ((index, tier) in tiers.withIndex()) {
                        val contribution = requireNotNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:${tier}_fluid_tank"), gui.context, models[index]))
                        assertFalse(contribution.complete, "Steam opacity and color-atlas overrides remain unsupported")
                        gui.context.textures.prepareDummyTextures()
                        val render = contribution.prototype.bake()
                        assertTrue(render is TintedItemRender)
                        assertEquals(render.getDisplay(DisplayPositions.GUI), models[index].display?.get(DisplayPositions.GUI))
                        val consumer = RecordingConsumer()
                        render.render(Vec3f.EMPTY, consumer, ItemStack(TestItem1), null)
                        assertEquals(consumer.colors.size, 22)
                        assertTrue(consumer.colors.contains(northColors[index]), "$tier north glass tint")
                        assertFalse(render.isFlat(ItemStack(TestItem1)))
                    }
                }
                assertNull(ItemModelContributions.prepare(id, gui.context, models.first()))
            }
            val capacities = listOf(32000, 64000, 128000, 256000, Int.MAX_VALUE)
            MekanismFluidTankConfigurations().use { config ->
                val toml = "[tier.fluid_tanks]\n" + tiers.zip(capacities).joinToString("\n") { (tier, value) -> "${tier}Storage=$value" }
                val payload = NeoForgeConfigPayload(MekanismFluidTankConfigurations.FILE_NAME, toml.encodeToByteArray())
                expectThrows(IllegalArgumentException::class.java) { config.capacity(session, "basic") }
                MekanismFluidTankModels.register("test:filled-tanks", config::capacityOrNull).use {
                    for ((index, tier) in tiers.withIndex()) {
                        val contribution = requireNotNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:${tier}_fluid_tank"), gui.context, models[index]))
                        gui.context.textures.prepareDummyTextures()
                        val render = contribution.prototype.bake()
                        assertTrue(render is ContainedCuboidItemRender)
                        if (index == 0) {
                            val awaitingConfig = RecordingConsumer()
                            render.render(Vec3f.EMPTY, awaitingConfig, filled("minecraft:water", 16000), null)
                            assertEquals(awaitingConfig.colors.size, 22, "Prepare before config sync keeps the shell without guessing capacity")
                            config.accept(session, payload)
                            expectThrows(IllegalArgumentException::class.java) { config.accept(session, payload) }
                        }
                        for ((fluid, color) in listOf("minecraft:water" to 0x3f76e4, "minecraft:lava" to 0xffffff, "mekanism:sulfuric_acid" to 0x82802b)) {
                            val stack = filled(fluid, capacities[index] / 2)
                            val consumer = RecordingConsumer()
                            render.render(Vec3f.EMPTY, consumer, stack, null)
                            assertEquals(consumer.colors.size, 27)
                            assertEquals(consumer.colors.take(5).toSet(), setOf(color))
                            val ys = consumer.positions.take(5).flatMap { positions -> (0..3).map { positions[it * 3 + 1] } }
                            assertEquals(ys.min(), 0.12375f)
                            assertEquals(ys.max(), 0.49958768f, 0.0000001f)
                            assertTrue(consumer.positions.take(5).none { positions -> (0..3).all { positions[it * 3 + 1] == 0.12375f } })
                            val projected = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                                var quads = 0
                                override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) { quads++ }
                            }
                            render.render(gui, Vec2f.EMPTY, projected, null, Vec2f(64f), stack, null)
                            assertEquals(projected.quads, 27)
                        }
                        val unsupported = RecordingConsumer()
                        render.render(Vec3f.EMPTY, unsupported, filled("mekanism:steam", 1000), null)
                        assertEquals(unsupported.colors.size, 22)
                    }
                }
                config.close()
                expectThrows(IllegalArgumentException::class.java) { config.capacity(session, "basic") }
            }
        }
    }

    private fun filled(fluid: String, amount: Int) = ItemStack(TestItem1, nbt = NbtProperty(mapOf(
        "neoforge:attachments" to mapOf("mekanism:fluid_tanks" to listOf(mapOf("Tank" to 0.toByte(), "stored" to mapOf("FluidName" to fluid, "Amount" to amount)))))))

    private class RecordingConsumer : BlockVertexConsumer {
        val colors = mutableListOf<Int>()
        val positions = mutableListOf<FloatArray>()
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            colors += tint.rgb
            this.positions += positions.copyOf()
        }
    }
}
