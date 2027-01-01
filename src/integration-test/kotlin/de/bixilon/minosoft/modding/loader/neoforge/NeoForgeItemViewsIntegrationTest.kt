/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.directory.DirectoryAssetsManager
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.item.*
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.modding.loader.external.ExternalModAssetsManager
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class NeoForgeItemViewsIntegrationTest {
    @Test fun `pinned MekaTool bakes right and left OBJ geometry with independent display transforms and real textures`() {
        val root=System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK")?.let(Path::of) ?: throw SkipException("Set pinned pack")
        val consumer=System.getenv("MINOSOFT_BUCKET_CONSUMER_ASSETS")?.let(Path::of) ?: throw SkipException("Set consumer resources")
        val target=NeoForgePackPreflight.inspect(root);val framework=NeoForgeLoaderAssets.manager(requireNotNull(target.loaderAssets));framework.load(null)
        val vanilla=DirectoryAssetsManager(consumer);vanilla.load(null)
        val mods=target.sources.map { ExternalModAssetsManager(it.path).also { it.load(null) } }
        try {
            IT.VERSION
            val rig=NativeSpriteTestRig(PriorityAssetsManager(vanilla,framework,*mods.toTypedArray()))
            ModRegistrationScope().use { scope ->
                scope.own(NeoForgeItemViews.register("test:item-views",setOf(ResourceLocation.of("mekanism:models/item/meka_tool.json"))));scope.own(NeoForgeObjModels.register("test:view-obj"))
                val model=requireNotNull(rig.items.loadItem(ResourceLocation.of("mekanism:item/meka_tool")))
                val definition=requireNotNull(model.views);assertEquals(definition.views.keys,setOf(DisplayPositions.FIRST_PERSON_LEFT_HAND,DisplayPositions.THIRD_PERSON_LEFT_HAND))
                assertTrue(requireNotNull(definition.base.quads).isNotEmpty())
                val prepared=requireNotNull(rig.items.prepare(model));rig.upload()
                val render=prepared.bake();val stack=ItemStack(requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")]))
                var total=0
                for(position in DisplayPositions.VALUES) {
                    val selected=render.resolve(stack,display=position)
                    val expected=definition.views[position] ?: definition.base
                    val capture=Capture();selected.render(Vec3f.EMPTY,capture,stack,null)
                    assertEquals(capture.positions.size,expected.quads!!.size,"Wrong context geometry: $position")
                    assertEquals(selected.getDisplay(position,stack),expected.display?.get(position))
                    assertFalse(selected.isFlat(stack));assertTrue(capture.positions.flatten().all { it.isFinite() })
                    total+=capture.positions.size
                }
                val gui=GuiCapture();render.render(rig.gui,Vec2f.EMPTY,gui,null,Vec2f(64f),stack,null)
                assertEquals(gui.faces,definition.base.quads!!.size)
                assertNotEquals(definition.base.quads!!.flatMap { it.vertices },definition.views.getValue(DisplayPositions.FIRST_PERSON_LEFT_HAND).quads!!.flatMap { it.vertices })
                println("NEOFORGE_ITEM_VIEWS source=meka_tool contexts=${DisplayPositions.VALUES.size} aggregate_faces=$total gui_faces=${gui.faces} png_decoded=true post_upload=true")
            }
        } finally { mods.forEach { it.unload() };framework.unload();vanilla.unload() }
    }
    @Test fun `context children resolve parents and predicates before geometry and reject recursive graphs`() {
        IT.VERSION
        val assets=MemoryAssetsManager()
        val image=java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_ARGB);image.setRGB(0,0,-1)
        val png=java.io.ByteArrayOutputStream();assertTrue(javax.imageio.ImageIO.write(image,"PNG",png))
        assets.push(ResourceLocation.of("test:textures/surface.png"),png.toByteArray())
        fun model(name: String,json: String)=assets.push(ResourceLocation.of("test:models/item/$name.json"),json)
        val cube="""{"textures":{"surface":"test:surface"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"north":{"texture":"#surface"}}}]}"""
        model("base",cube);model("alternate",cube.replace("\"faces\":{","\"faces\":{\"south\":{\"texture\":\"#surface\"},"))
        model("left","""{"parent":"test:item/base","overrides":[{"predicate":{"test:choice":1},"model":"test:item/alternate"}]}""")
        model("root","""{"loader":"neoforge:separate_transforms","base":{"parent":"test:item/base"},"perspectives":{"firstperson_lefthand":{"parent":"test:item/left"}}}""")
        val rig=NativeSpriteTestRig(assets)
        NeoForgeItemViews.register("test:child-views").use {
            val definition=requireNotNull(rig.items.loadItem(ResourceLocation.of("test:item/root")))
            val proto=requireNotNull(rig.items.prepare(definition));rig.upload();val render=proto.bake()
            val stack=ItemStack(requireNotNull(rig.session.registries.item[ResourceLocation.of("minecraft:stone")]))
            val left=render.resolve(stack,display=DisplayPositions.FIRST_PERSON_LEFT_HAND)
            val alternate=render.resolve(stack,ItemPredicateContext(values=mapOf(ResourceLocation.of("test:choice") to 1f)),DisplayPositions.FIRST_PERSON_LEFT_HAND)
            assertNotSame(left,alternate)
            var chain: ItemRender=alternate
            repeat(64) { chain=ContextItemRender(chain,emptyMap()) }
            assertSame(chain.resolve(stack),alternate)
            val tooDeep=ContextItemRender(chain,emptyMap())
            expectThrows(IllegalArgumentException::class.java) { tooDeep.resolve(stack) }
            val capture=Capture();alternate.render(Vec3f.EMPTY,capture,stack,null);assertEquals(capture.positions.size,2)
            model("cycle","""{"loader":"neoforge:separate_transforms","base":{"parent":"test:item/cycle"},"perspectives":{}}""")
            val cycle=requireNotNull(rig.items.loadItem(ResourceLocation.of("test:item/cycle")))
            expectThrows(IllegalArgumentException::class.java) { rig.items.prepare(cycle) }
            val raw=mapOf<String,Any>("loader" to "neoforge:separate_transforms","base" to emptyMap<String,Any>(),"perspectives" to emptyMap<String,Any>())
            expectThrows(IllegalArgumentException::class.java) { NeoForgeItemViews.normalize(raw+mapOf("perspectives" to mapOf("typo" to emptyMap<String,Any>()))) }
            expectThrows(IllegalArgumentException::class.java) { NeoForgeItemViews.normalize(raw+mapOf("unknown" to true)) }
            val legacy=raw+mapOf("perspectives" to mapOf("first_person_left_hand" to emptyMap<String,Any>()))
            expectThrows(IllegalArgumentException::class.java) { NeoForgeItemViews.normalize(legacy) }
            assertNotNull(NeoForgeItemViews.normalize(legacy,true)[ModelItemViews.FIELD])
            expectThrows(IllegalArgumentException::class.java) { NeoForgeItemViews.normalize(raw+mapOf("perspectives" to mapOf("first_person_left_hand" to emptyMap<String,Any>(),"firstperson_lefthand" to emptyMap<String,Any>())),true) }
        }
    }
    private class Capture: BlockVertexConsumer {
        val positions=mutableListOf<List<Float>>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) { this.positions+=positions.toList() }
    }
    private class GuiCapture: GuiVertexConsumer {
        var faces=0
        override fun addQuad(positions: FloatArray,uv: PackedUVArray,texture: ShaderTexture,tint: RGBAColor,options: GUIVertexOptions?) { faces++ }
        override fun addQuad(startX: Float,startY: Float,endX: Float,endY: Float,texture: ShaderTexture,uvStartX: Float,uvStartY: Float,uvEndX: Float,uvEndY: Float,tint: RGBAColor,options: GUIVertexOptions?) { faces++ }
        override fun addQuad(start: Vec2f,end: Vec2f,tint: RGBAColor,options: GUIVertexOptions?) = error("Unexpected untextured quad")
        override fun addChar(start: Vec2f,end: Vec2f,texture: ShaderTexture,uvStart: Vec2f,uvEnd: Vec2f,italic: Boolean,tint: RGBAColor,options: GUIVertexOptions?) = error("Unexpected character")
    }
}
