/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.container.TestItem1
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GuiMeshCache
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.item.*
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.PremultipliedTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile
import javax.imageio.ImageIO

class MekanismDisassemblerModelsIntegrationTest {
    @Test fun `original source disassembler retains blade opacity and distinct blend in GUI and native meshes`() {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_PACK") ?: throw SkipException("Set exact prepared Mekanism pack"))
        val source=NeoForgePackPreflight.inspect(root).sources.single { it.artifact.mods.single().id=="mekanism" }
        IT.VERSION
        val gui=GuiRenderTestUtil.create()
        val session=createSession(version="1.20.4")
        val loader=createLoader()
        gui.context::session.forceSet(session); gui.context::models.forceSet(loader); loader::context.forceSet(gui.context)
        ZipFile(source.path.toFile()).use { zip ->
            val text=zip.getInputStream(zip.getEntry("assets/mekanism/models/item/atomic_disassembler.json")).use { it.readBytes().decodeToString() }
            val assets=loader.createAssets(mapOf("mekanism:item/atomic_disassembler" to text))
            session::assets.forceSet(assets.box())
            val item=requireNotNull(ItemLoader(loader).loadItem(ResourceLocation.of("mekanism:item/atomic_disassembler")))
            val id=ResourceLocation.of("mekanism:atomic_disassembler")
            val image=zip.getInputStream(zip.getEntry("assets/mekanism/render/atomic_disassembler.png")).use(ImageIO::read)
            assertEquals(image.width,64); assertEquals(image.height,32); image.flush()
            repeat(2) {
                MekanismDisassemblerModels.register("test:disassembler").use {
                    expectThrows(IllegalArgumentException::class.java) { MekanismDisassemblerModels.register("test:duplicate") }
                    assertNull(ItemModelContributions.prepare(id,gui.context,ItemModel(textures=null,elements=emptyList(),builtinEntity=true)))
                    val contribution=requireNotNull(ItemModelContributions.prepare(id,gui.context,item))
                    assertFalse(contribution.complete)
                    gui.context.textures.prepareDummyTextures()
                    val model=contribution.prototype.bake() as AnimatedPartsItemRender
                    assertEquals(model.blends,listOf(ItemPartBlend.PREMULTIPLIED))
                    assertEquals(model.animationRevision(),0L)
                    for(position in de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions.values()) assertEquals(model.getDisplay(position),item.display?.get(position))
                    val stack=ItemStack(TestItem1)
                    val colors=mutableListOf<RGBAColor>()
                    val textures=mutableListOf<ShaderTexture>()
                    val consumer=object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
                            assertTrue(positions.all(Float::isFinite)); colors+=tint; textures+=texture
                        }
                    }
                    model.render(gui,Vec2f.EMPTY,consumer,null,Vec2f(64f),stack,null)
                    assertEquals(colors.size,96)
                    assertEquals(colors.count { it.alpha==255 },66)
                    assertEquals(colors.count { it.alpha==191 },30)
                    // The GUI draws the faces from back to front, so the materials are mixed.
                    for((color,texture) in colors zip textures) assertEquals(texture is PremultipliedTexture,color.alpha==191)
                    val (blades,solid)=textures.partition { it is PremultipliedTexture }
                    val base=solid.first().shaderId
                    for(texture in blades) assertEquals(texture.shaderId,base or PremultipliedTexture.FLAG,"Material flag leaves array/layer unchanged")
                    expectThrows(IllegalArgumentException::class.java) { PremultipliedTexture(blades.last()) }
                    val cache=GuiMeshCache(gui.context,Vec2f(100f))
                    try {
                        val color=RGBAColor(255,128,64,191)
                        for(texture in listOf(solid.first(),blades.last())) cache.addQuad(0f,0f,10f,10f,texture,0f,0f,1f,1f,color,GUIVertexOptions(alpha=.5f))
                        assertEquals(cache.data.size,48,"Keep the existing six-float GUI vertex ABI")
                        val ordinary=RGBAColor(cache.data[5].toRawBits())
                        val premultiplied=RGBAColor(cache.data[29].toRawBits())
                        assertEquals(ordinary,RGBAColor(255,128,64,95))
                        assertEquals(premultiplied,RGBAColor(127,64,32,95),"GUI fading scales source-one RGB separately from the material's opacity")
                        assertEquals(cache.data[28].toRawBits(),blades.last().shaderId)
                    } finally { cache.data.clear() }

                    val retained=RetainedItemParts(gui.context,model,stack,null)
                    val meshes=mutableListOf<Mesh>()
                    try {
                        retained.load(); retained.prepare(stack)
                        retained.drawMaterials(Mat4f(),false) { mesh,_,blend -> meshes+=mesh; assertEquals(blend,ItemPartBlend.STRAIGHT) }
                        retained.drawMaterials(Mat4f(),true) { mesh,_,blend -> meshes+=mesh; assertEquals(blend,ItemPartBlend.PREMULTIPLIED) }
                        assertEquals(meshes.size,2)
                        assertTrue(meshes.all { it.state==MeshStates.LOADED })
                    } finally { retained.close(); retained.close() }
                    assertTrue(meshes.all { it.state==MeshStates.UNLOADED })
                    expectThrows(IllegalArgumentException::class.java) { AnimatedPartsItemRender(model.base,model.parts,{ listOf(Mat4f()) },{ 0 },blends=emptyList()) }
                }
                assertNull(ItemModelContributions.prepare(id,gui.context,item))
            }
        }
    }

}
