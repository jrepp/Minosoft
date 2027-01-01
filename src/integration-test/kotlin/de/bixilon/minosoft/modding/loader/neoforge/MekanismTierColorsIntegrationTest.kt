/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.assets.util.InputStreamUtil.readJsonObject
import de.bixilon.minosoft.data.container.TestItem1
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.zip.ZipFile
import javax.imageio.ImageIO

class MekanismTierColorsIntegrationTest {
    private val markers = intArrayOf(0xffff2020.toInt(), 0x0120ff20, 0x802020ff.toInt(), 0xffffc020.toInt(), 0)
    private val expected = listOf(0xff2020, 0x20ff20, 0x2020ff, 0xffc020, 0x585858)
    private fun png(width: Int = 16, height: Int = 16): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (i in markers.indices) if (i < width) image.setRGB(i, 0, markers[i])
        return ByteArrayOutputStream().also { assertTrue(ImageIO.write(image, "png", it)); image.flush() }.toByteArray()
    }
    private fun source(): Path = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned original pack")))
        .sources.single { it.artifact.mods.single().id == "mekanism" }.path

    @Test fun `original marker order and selected pack RGB preserve partial alpha and transparent fallback`() {
        ZipFile(source().toFile()).use { zip ->
            val bytes = zip.getInputStream(zip.getEntry("assets/mekanism/${MekanismTierColors.resource.path}")).use { it.readBytes() }
            val image = ImageIO.read(bytes.inputStream())
            val original = MemoryAssetsManager().also { it.push(MekanismTierColors.resource, bytes) }
            val colors = MekanismTierColors.load(original)
            val tiers = listOf("basic", "advanced", "elite", "ultimate", "creative")
            assertEquals(colors.keys.toList(), tiers)
            for ((i, tier) in tiers.withIndex()) assertEquals(colors.getValue(tier), image.getRGB(i, 0) and 0xffffff)
            image.flush()
            val selected = MemoryAssetsManager().also { it.push(MekanismTierColors.resource, png()) }
            val overrides = MekanismTierColors.load(PriorityAssetsManager(selected, original))
            assertEquals(overrides.values.toList(), expected)
            assertEquals(MekanismTierColors.load(original), colors, "Selected pack colors must not leak into another asset generation")
            expectThrows(UnsupportedOperationException::class.java) { (overrides as MutableMap<String, Int>)["basic"] = 0 }
            println("MEKANISM_TIER_PALETTE source=original tiers=5 selected_override=true nonzero_marker_alpha_ignored=true transparent_fallback=true")
        }
    }

    @Test fun `missing broken oversized and undersized atlases keep initial defaults without partial publication`() {
        val assets = MemoryAssetsManager()
        assertEquals(MekanismTierColors.load(assets), MekanismTierColors.defaults)
        for (invalid in listOf(byteArrayOf(1, 2, 3), png(4, 1), png(257, 1), png().copyOf(40), ByteArray(1024 * 1024 + 2))) {
            assets.push(MekanismTierColors.resource, invalid)
            assertEquals(MekanismTierColors.load(assets), MekanismTierColors.defaults)
        }
        assets.push(MekanismTierColors.resource, png(5, 1))
        assertEquals(MekanismTierColors.load(assets).values.toList(), expected, "Five first-row markers need no invented sixteen-pixel width requirement")
    }

    @Test fun `five original cube cores and tank shells use immutable prepared palette colors`() {
        IT.VERSION
        val gui = GuiRenderTestUtil.create(); val session = createSession(version = "1.20.4"); val loader = createLoader()
        gui.context::session.forceSet(session); gui.context::models.forceSet(loader)
        val tiers = listOf("basic", "advanced", "elite", "ultimate", "creative")
        ZipFile(source().toFile()).use { zip ->
            val names = listOf("block/energy_cube/base", "block/fluid_tank", "block/fluid_tank_base") +
                tiers.flatMap { listOf("block/energy_cube/$it", "item/${it}_energy_cube", "item/${it}_fluid_tank") }
            val assets = loader.createAssets(names.associate { name -> "mekanism:$name" to zip.getInputStream(zip.getEntry("assets/mekanism/models/$name.json")).use { it.readBytes().decodeToString() } } + ("minecraft:block/block" to "{}"))
            assets.push(MekanismTierColors.resource, png()); session::assets.forceSet(assets.box())
            val half = ItemStack(TestItem1, nbt = NbtProperty(mapOf("neoforge:attachments" to mapOf("mekanism:energy_containers" to listOf(mapOf("Container" to 0, "stored" to "50"))))))
            MekanismEnergyCubeModels.register("test:palette-cubes") { _, _ -> 1000000.toBigInteger() }.use {
                MekanismFluidTankModels.register("test:palette-tanks").use {
                    for ((i, tier) in tiers.withIndex()) {
                        fun model(kind: String): ItemModel = ItemModel.deserialize(ItemModel(textures = null, builtinEntity = true), assets[ResourceLocation.of("mekanism:models/item/${tier}_$kind.json")].readJsonObject())
                        val cubePrototype = requireNotNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:${tier}_energy_cube"), gui.context, model("energy_cube"))).prototype
                        val tankPrototype = requireNotNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:${tier}_fluid_tank"), gui.context, model("fluid_tank"))).prototype
                        gui.context.textures.prepareDummyTextures()
                        val cube = cubePrototype.bake(); val tank = tankPrototype.bake()
                        val texture = gui.context.textures.static.create(MekanismEnergyCore.texture)
                        val recording = Recording(); cube.render(Vec3f.EMPTY, recording, half, null)
                        val core = recording.quads.filter { it.first === texture }.map { it.second }
                        assertEquals(core.size, 6)
                        assertTrue(core.all { it.rgb == expected[i] && it.alpha == 127 }, "$tier marker alpha must not multiply charge opacity")
                        val shell = Recording(); tank.render(Vec3f.EMPTY, shell, ItemStack(TestItem1), null)
                        val shade = (0..2).map { ((expected[i] shr (16 - it * 8) and 255) * .8f).toInt() }
                        assertTrue(shell.quads.any { it.second.rgb == (shade[0] shl 16 or (shade[1] shl 8) or shade[2]) }, "$tier authored tank face gets tier tint")
                        assets.push(MekanismTierColors.resource, png(4, 1))
                        val again = Recording(); cube.render(Vec3f.EMPTY, again, half, null)
                        assertEquals(again.quads.filter { it.first === texture }.map { it.second }, core, "A baked model owns its palette snapshot")
                        assets.push(MekanismTierColors.resource, png())
                    }
                }
            }
            assertNull(ItemModelContributions.prepare(ResourceLocation.of("mekanism:basic_fluid_tank"), gui.context, ItemModel(textures = null, builtinEntity = true)))
        }
    }
    private class Recording : BlockVertexConsumer {
        val quads = mutableListOf<Pair<ShaderTexture, RGBAColor>>()
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) = addQuad(offset, positions, uv, texture, light, tint.rgba(), ao)
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray) { quads += texture to tint }
    }
}
