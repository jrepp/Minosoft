/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.container.TestItem1
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.items.GUIItemAnimations
import de.bixilon.minosoft.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.item.*
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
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

class MekanismWindItemModelsIntegrationTest {
    @Test fun `source wind body and rotor use retained meshes fixed GUI projection and owned animation invalidation`() {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact prepared Generators pack"))
        val source=NeoForgePackPreflight.inspect(root).sources.single { it.artifact.mods.single().id=="mekanismgenerators" }
        IT.VERSION
        val gui=GuiRenderTestUtil.create()
        val session=createSession(version="1.20.4")
        val loader=createLoader()
        gui.context::session.forceSet(session); gui.context::models.forceSet(loader); loader::context.forceSet(gui.context)
        ZipFile(source.path.toFile()).use { zip ->
            val text=zip.getInputStream(zip.getEntry("assets/mekanismgenerators/models/item/wind_generator.json")).use { it.readBytes().decodeToString() }
            val assets=loader.createAssets(mapOf("mekanismgenerators:item/wind_generator" to text))
            session::assets.forceSet(assets.box())
            val item=requireNotNull(ItemLoader(loader).loadItem(ResourceLocation.of("mekanismgenerators:item/wind_generator")))
            val id=ResourceLocation.of("mekanismgenerators:wind_generator")
            val image=zip.getInputStream(zip.getEntry("assets/mekanismgenerators/render/wind_generator.png")).use(ImageIO::read)
            assertEquals(image.width,128); assertEquals(image.height,128); image.flush()
            repeat(2) {
                MekanismWindItemModels.register("test:wind") { true }.use {
                    expectThrows(IllegalArgumentException::class.java) { MekanismWindItemModels.register("test:duplicate") { true } }
                    assertNull(ItemModelContributions.prepare(id,gui.context,ItemModel(textures=null,elements=emptyList(),builtinEntity=true)))
                    val contribution=requireNotNull(ItemModelContributions.prepare(id,gui.context,item))
                    assertFalse(contribution.complete)
                    gui.context.textures.prepareDummyTextures()
                    val render=contribution.prototype.bake() as AnimatedPartsItemRender
                    assertEquals(render.parts.size,1)
                    assertFalse(render.isFlat(ItemStack(TestItem1)))
                    var revision=0L
                    val pose=MMat4f()
                    val controlled=AnimatedPartsItemRender(render.base,render.parts,{ listOf(pose.unsafe) },{ revision },render.bounds)
                    val stack=ItemStack(TestItem1)
                    val initial=project(gui,controlled,stack)
                    assertEquals(initial.size,126)
                    val snapshot=controlled.snapshot(stack)
                    pose.rotateZAssign(1.2f)
                    assertEquals((snapshot.single()*Vec3f(1f,0f,0f)).x,1f,"Published pose must not alias callback backing storage")
                    val changed=project(gui,controlled,stack)
                    // The GUI draws the faces from back to front, so a turned rotor changes their order.
                    val stationary=changed.map { it.toList() }.toMutableList()
                    val moved=initial.count { !stationary.remove(it.toList()) }
                    assertTrue(moved in 1..48,"Fixed GUI bounds must keep body geometry stationary: $moved")
                    val parts=RetainedItemParts(gui.context,controlled,stack,null)
                    parts.load(); parts.load()
                    val meshes=mutableListOf<Mesh>()
                    parts.prepare(stack); parts.draw(Mat4f(),false) { mesh,_ -> meshes+=mesh }
                    assertEquals(meshes.size,2)
                    repeat(4) {
                        parts.prepare(stack)
                        val retained=mutableListOf<Mesh>()
                        parts.draw(Mat4f(),false) { mesh,_ -> retained+=mesh }
                        assertSame(retained[0],meshes[0]); assertSame(retained[1],meshes[1])
                    }
                    val queue=mutableListOf<()->Unit>()
                    val owner=RetainedItemPartsOwner { queue+=it }
                    owner.install(parts); owner.retire()
                    assertNull(owner.current); assertEquals(queue.size,1)
                    owner.close(); queue.single().invoke(); owner.close()
                    assertTrue(meshes.all { it.state==MeshStates.UNLOADED })
                    expectThrows(IllegalStateException::class.java) { parts.prepare(stack) }
                    val copies=RetainedItemParts(gui.context,controlled,stack,null,listOf(Vec3f.EMPTY,Vec3f(.2f,0f,0f)))
                    try {
                        copies.load(); copies.prepare(stack)
                        val draws=mutableListOf<Pair<Mesh,Vec3f>>()
                        copies.draw(Mat4f(),false) { mesh,matrix -> draws+=mesh to (matrix*Vec3f.EMPTY) }
                        assertEquals(draws.size,4)
                        assertSame(draws[0].first,draws[2].first); assertSame(draws[1].first,draws[3].first)
                        assertEquals(draws[2].second.x-draws[0].second.x,.2f,.0001f)
                    } finally { copies.close() }
                    val parent=element(gui)
                    val child=element(gui).apply { this.parent=parent }
                    val animations=GUIItemAnimations()
                    animations.track(child,controlled)
                    child.cacheUpToDate=true; parent.cacheUpToDate=true
                    animations.poll(); assertTrue(child.cacheUpToDate); assertTrue(parent.cacheUpToDate)
                    revision++
                    animations.poll(); assertFalse(child.cacheUpToDate); assertFalse(parent.cacheUpToDate)
                    animations.track(child,null)
                    child.cacheUpToDate=true; parent.cacheUpToDate=true; revision++
                    animations.poll(); assertTrue(child.cacheUpToDate); assertTrue(parent.cacheUpToDate)
                    val invalid=AnimatedPartsItemRender(render.base,render.parts,{ emptyList() },{ 0 })
                    expectThrows(IllegalArgumentException::class.java) { RetainedItemParts(gui.context,invalid,stack,null) }
                    pose.scaleAssign(Vec3f(Float.NaN))
                    expectThrows(IllegalArgumentException::class.java) { controlled.snapshot(stack) }
                }
                assertNull(ItemModelContributions.prepare(id,gui.context,item))
            }
        }
    }

    private fun element(gui: de.bixilon.minosoft.gui.rendering.gui.GUIRenderer)=object: Element(gui) {
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?)=Unit
        override fun forceSilentApply()=Unit
    }
    private fun project(gui: de.bixilon.minosoft.gui.rendering.gui.GUIRenderer, render: ItemRender, stack: ItemStack): List<FloatArray> {
        val quads=mutableListOf<FloatArray>()
        val consumer=object: GuiVertexConsumer by DummyGuiVertexConsumer() {
            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) { quads+=positions.copyOf() }
        }
        render.render(gui,Vec2f.EMPTY,consumer,null,Vec2f(64f),stack,null)
        return quads
    }
}
