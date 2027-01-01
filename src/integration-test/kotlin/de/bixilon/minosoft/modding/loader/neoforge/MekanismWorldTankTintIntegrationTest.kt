/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.TintedBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.TintedBlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.models.block.state.variant.SingleVariantBlockModel
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.tint.sampler.TerrainTintCache
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.Random
import java.util.zip.ZipFile
import javax.imageio.ImageIO

class MekanismWorldTankTintIntegrationTest {
    private val tiers = listOf("basic", "advanced", "elite", "ultimate", "creative")
    private val custom = listOf(0xff2020, 0x20ff20, 0x2020ff, 0, 0x585858)
    private fun palette(): ByteArray {
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val markers = intArrayOf(0xffff2020.toInt(), 0x0120ff20, 0x802020ff.toInt(), 0xff000000.toInt(), 0)
        markers.forEachIndexed { i, v -> image.setRGB(i, 0, v) }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it); image.flush() }.toByteArray()
    }
    private fun fixture(custom: Boolean, run: (NativeSpriteTestRig, List<de.bixilon.minosoft.data.registries.blocks.types.Block>) -> Unit) {
        val pack = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set original pack")))
        IT.VERSION
        val assets = MemoryAssetsManager()
        ZipFile(pack.sources.single { it.artifact.mods.single().id == "mekanism" }.path.toFile()).use { zip ->
            for (name in listOf("fluid_tank", "fluid_tank_base", "fluid_tank_active")) {
                assets.push(ResourceLocation.of("mekanism:models/block/$name.json"), zip.getInputStream(zip.getEntry("assets/mekanism/models/block/$name.json")).use { it.readBytes() })
            }
            for (tier in tiers) {
                val name = "blockstates/${tier}_fluid_tank.json"
                assets.push(ResourceLocation.of("mekanism:$name"), zip.getInputStream(zip.getEntry("assets/mekanism/$name")).use { it.readBytes() })
            }
            assets.push(ResourceLocation.of("minecraft:models/block/block.json"), "{}")
            assets.push(MekanismTierColors.resource, if (custom) palette() else zip.getInputStream(zip.getEntry("assets/mekanism/${MekanismTierColors.resource.path}")).use { it.readBytes() })
        }
        val rig = NativeSpriteTestRig(assets, 1)
        MekanismFluidTankWorldModels.register("test:tank-tints").use {
            SessionContentBridge.register("test:tank-tint-content", pack.content) { it === rig.session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(rig.session))
                rig.session.events.fire(RegistriesLoadEvent(rig.session, rig.session.registries, RegistriesLoadEvent.States.POST))
                run(rig, tiers.map { requireNotNull(rig.session.registries.block[ResourceLocation.of("mekanism:${it}_fluid_tank")]) })
            }
        }
        assertFalse(BlockModelContributions.contains(ResourceLocation.of("mekanism:basic_fluid_tank")))
    }
    @Test fun `all original tank state shells retain geometry lighting and palette colors including opaque black`() {
        for (selected in listOf(false, true)) fixture(selected) { rig, blocks ->
            for ((i, block) in blocks.withIndex()) {
                val prototype = requireNotNull(rig.loader.block.loadState(block))
                rig.gui.context.textures.prepareDummyTextures(); prototype.bake(rig.gui.context, block)
                val rgb = if (selected) custom[i] else MekanismTierColors.defaults.getValue(tiers[i])
                val expectedNorth = (rgb shr 16 and 255) * 4 / 5 shl 16 or ((rgb shr 8 and 255) * 4 / 5 shl 8) or ((rgb and 255) * 4 / 5)
                for (state in block.states) {
                    val model = requireNotNull(state.model)
                    assertTrue(model is TintedBlockRender)
                    val consumer = Recording()
                    val props = WorldRenderProps(Vec3f.EMPTY, consumer, Random(1), arrayOfNulls(6), ByteArray(7) { -1 }, ChunkMeshDetails.ALL, null)
                    assertTrue(model.render(props, BlockPosition(0, 0, 0), state, null, null))
                    assertEquals(consumer.colors.size, 22)
                    assertTrue(expectedNorth in consumer.colors, "${tiers[i]} original face tint")
                    if (rgb == 0) assertTrue(consumer.colors.count { it == 0 } >= 4, "Opaque black remains black")
                    assertSame(model.getParticleTexture(null, BlockPosition(0, 0, 0)), model.particle)
                }
            }
        }
    }
    @Test fun `explicit selected geometry keeps its own faces while only indexed material colors change`() {
        fixture(true) { rig, blocks ->
            val raw = """{"textures":{"all":"test:white"},"elements":[{"from":[2,2,2],"to":[14,14,14],"faces":{"north":{"texture":"#all","tintindex":1},"up":{"texture":"#all"}}}]}"""
            val source = SingleBlockStateApply(BlockModel.deserialize(null, ModelData.read(raw.byteInputStream())))
            val original = SingleVariantBlockModel(source)
            val tinted = BlockModelContributions.prepare(rig.gui.context, blocks[3], original)
            assertTrue(tinted is TintedBlockModel)
            val a = requireNotNull(tinted.choose(emptyMap())); val b = requireNotNull(tinted.choose(emptyMap()))
            assertSame(a, b)
            a.load(rig.gui.context.textures); rig.gui.context.textures.prepareDummyTextures()
            val render = requireNotNull(a.bake()); assertSame(render, a.bake())
            val output = Recording(); render.render(output, blocks[3].states.default, null, Vec3f.EMPTY, ByteArray(7) { -1 })
            assertEquals(output.colors.toSet(), setOf(0, 0xffffff)); assertEquals(output.colors.size, 2)
        }
    }
    @Test fun `fixed palettes copy input and bypass biome tint replacement without dropping render state`() {
        fixture(true) { _, blocks ->
            val state = blocks[0].states.default
            val input = intArrayOf(0xffffff, 0)
            val cache = TerrainTintCache({ _, _ -> RGBArray(intArrayOf(0, 0xff00ff)) }, { _, _ -> RGBColor(0xff00ff) })
            lateinit var received: WorldRenderProps
            val delegate = object : BlockRender by SingleBlockStateApply(BlockModel(elements = emptyList(), textures = emptyMap())).bake()!! {
                override fun render(props: WorldRenderProps, position: BlockPosition, state: de.bixilon.minosoft.data.registries.blocks.state.BlockState, entity: de.bixilon.minosoft.data.entities.block.BlockEntity?, tints: RGBArray?): Boolean {
                    received = props; assertEquals(requireNotNull(tints).array, intArrayOf(0xffffff, 0)); return true
                }
            }
            val fixed = TintedBlockRender(delegate, RGBArray(input)); input[1] = 0xff0000
            val props = WorldRenderProps(Vec3f(1f), Recording(), Random(2), arrayOfNulls(6), ByteArray(7) { 5 }, ChunkMeshDetails.ALL, null, tintCache = cache)
            assertTrue(fixed.render(props, BlockPosition(0, 0, 0), state, null, null))
            assertNull(received.tintCache); assertSame(received.mesh, props.mesh); assertSame(received.light, props.light); assertSame(received.neighbours, props.neighbours); assertSame(received.random, props.random); assertEquals(received.offset, props.offset)
            assertNull(TintedBlockModel(object : de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel { override fun choose(properties: Map<de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty<*>, Any>, unconditional: Boolean) = null }, RGBArray(intArrayOf(0))).choose(emptyMap()))
        }
    }
    private class Recording : BlockVertexConsumer {
        val colors = mutableListOf<Int>()
        override fun addQuad(offset: Vec3f, positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) { colors += tint.rgb }
        override fun addQuad(offset: Vec3f, positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray) { colors += tint.rgb }
    }
}
