/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelOverridePrototype
import de.bixilon.minosoft.gui.rendering.models.item.ItemPredicate
import de.bixilon.minosoft.gui.rendering.models.item.ModelSpriteLayers
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class NativeSpriteBehaviorIntegrationTest {
    @Test fun `native masks use all animated frames and predicate replacement wins over prepared sprite geometry`() {
        IT.VERSION
        val assets=MemoryAssetsManager()
        assets.push(ResourceLocation.of("test:textures/animated.png"),png(1,2,intArrayOf(0,0xffffffff.toInt())))
        assets.push(ResourceLocation.of("test:textures/animated.png.mcmeta"),"""{"animation":{"width":1,"height":1,"frametime":1,"frames":[0,1]}}""")
        assets.push(ResourceLocation.of("test:textures/material.png"),png(1,1,intArrayOf(0xffffffff.toInt())))
        assets.push(ResourceLocation.of("test:textures/alternate.png"),png(1,1,intArrayOf(0xff0000ff.toInt())))
        val rig=NativeSpriteTestRig(assets)
        val sprite=ItemModel(textures=emptyMap(),spriteLayers=ModelSpriteLayers(listOf(ModelSpriteLayers.Layer("test:animated","test:material"))))
        val normal=requireNotNull(sprite.load(rig.gui.context.textures))
        val replaced=requireNotNull(sprite.load(rig.gui.context.textures))
        val alternative=requireNotNull(ItemModel(textures=mapOf("layer0" to ResourceLocation.of("test:textures/alternate.png"))).load(rig.gui.context.textures))
        replaced.withOverrides(listOf(ItemModelOverridePrototype(ItemPredicate(emptyMap()),alternative)))
        rig.upload()
        val stack=ItemStack(requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")]))
        val capture=Capture();normal.bake().render(Vec3f.EMPTY,capture,stack,null)
        assertEquals(capture.faces.size,6,"The first transparent frame must not erase later opaque geometry")
        capture.faces.clear();replaced.bake().render(Vec3f.EMPTY,capture,stack,null)
        assertEquals(capture.faces.size,1)
        assertSame(capture.faces.single().texture,rig.gui.context.textures.static[ResourceLocation.of("test:textures/alternate.png")])
    }
    @Test fun `optional cover mask tint emissive policy and gas flip normalize into ordinary native layers`() {
        IT.VERSION
        val assets=MemoryAssetsManager()
        assets.push(ResourceLocation.of("test:textures/base.png"),png(2,2,intArrayOf(-1,0,-1,0)))
        assets.push(ResourceLocation.of("test:textures/mask.png"),png(2,2,intArrayOf(0,-1,0,0)))
        assets.push(ResourceLocation.of("test:textures/cover.png"),png(2,2,intArrayOf(0,0,-1,0)))
        assets.push(ResourceLocation.of("test:textures/fluid.png"),png(2,2,IntArray(4) { -1 }))
        val visual=NeoForgeFluidContainerModels.Fluid("test:fluid",RGBAColor(50,100,150,128),4,true)
        val raw=mapOf<String,Any>("loader" to "neoforge:fluid_container","fluid" to "test:fluid","flip_gas" to true,
            "textures" to mapOf("base" to "test:base","fluid" to "test:mask","cover" to "test:cover"))
        val normalized=NeoForgeFluidContainerModels.normalize(raw) { if(it=="test:fluid") visual else null }
        val model=ItemModel.deserialize(null,normalized)
        assertTrue(model.spriteLayers!!.flip);assertTrue(model.spriteLayers!!.layers[1].unlit)
        assertEquals(model.spriteLayers!!.layers[2].texture,"#base")
        val rig=NativeSpriteTestRig(assets);val prototype=requireNotNull(model.load(rig.gui.context.textures));rig.upload()
        val stack=ItemStack(requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")]))
        val capture=Capture();prototype.bake().render(Vec3f.EMPTY,capture,stack,null)
        val fluid=rig.gui.context.textures.static[ResourceLocation.of("test:textures/fluid.png")]
        val contents=capture.faces.filter { it.texture===fluid }
        assertEquals(contents.size,6);assertTrue(contents.all { it.color==visual.color && it.light==255 })
        assertTrue(contents.all { face -> face.positions.filterIndexed { i,_ -> i%3!=2 }.all { it in -.00001f..0.50001f } })
        val base=rig.gui.context.textures.static[ResourceLocation.of("test:textures/base.png")]
        assertEquals(capture.faces.count { it.texture===base },16,"Ten shell faces plus six cover faces use the base sprite")
        val normal=ItemModel.deserialize(null,NeoForgeFluidContainerModels.normalize(raw+mapOf("cover_is_mask" to false,"apply_fluid_luminosity" to false,"flip_gas" to false)) { visual })
        assertFalse(normal.spriteLayers!!.flip);assertFalse(normal.spriteLayers!!.layers[1].unlit)
        assertEquals(normal.spriteLayers!!.layers[2].texture,"#cover")
        expectThrows(IllegalArgumentException::class.java) { NeoForgeFluidContainerModels.normalize(raw) { null } }
        expectThrows(IllegalArgumentException::class.java) { NeoForgeFluidContainerModels.normalize(raw+mapOf("flip_gas" to 1)) { visual } }
        expectThrows(IllegalArgumentException::class.java) { NeoForgeFluidContainerModels.normalize(raw+mapOf("unknown" to true)) { visual } }
    }
    private fun png(width: Int,height: Int,pixels: IntArray): ByteArray {
        val image=BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0,0,width,height,pixels,0,width)
        return ByteArrayOutputStream().also { require(ImageIO.write(image,"PNG",it)) }.toByteArray()
    }
    private data class Face(val texture: ShaderTexture,val color: RGBAColor,val light: Int,val positions: FloatArray)
    private class Capture : BlockVertexConsumer {
        val faces=mutableListOf<Face>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) =
            addQuad(offset,positions,uv,texture,light,tint.rgba(),ao)
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBAColor,ao: IntArray) { faces+=Face(texture,tint,light,positions.copyOf()) }
    }
}
