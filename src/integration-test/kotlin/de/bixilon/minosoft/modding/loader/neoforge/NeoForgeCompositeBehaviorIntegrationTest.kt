/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.assets.audit.ContentAssetAudit
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.loader.ItemLoader
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

class NeoForgeCompositeBehaviorIntegrationTest {
    @Test fun `native assembly preserves child texture scope item pass order root display and attached oriented UVs`() {
        IT.VERSION
        val assets=MemoryAssetsManager()
        assets.push(ResourceLocation.of("test:models/geometry/red.json"),"""{"textures":{"0":"test:block/red"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"south":{"texture":"#0","uv":[0,0,16,16]},"up":{"texture":"#0","uv":[0,0,16,16]}}}]}""")
        assets.push(ResourceLocation.of("test:models/root.json"),"""{"loader":"neoforge:composite","textures":{"0":"test:block/wrong"},"display":{"gui":{"translation":[0,4,0]}},"children":{"red":{"parent":"test:geometry/red"},"blue":{"parent":"test:geometry/red","textures":{"0":"test:block/blue"},"transform":{"origin":"center","rotation":[0,0,90]}}},"item_render_order":["blue","red","blue"]}""")
        val session=createSession(version="1.20.4");session::assets.forceSet(assets.box())
        val gui=GuiRenderTestUtil.create();gui.context::session.forceSet(session);gui.context::contentAssetAudit.forceSet(ContentAssetAudit())
        val loader=createLoader();loader::context.forceSet(gui.context);gui.context::models.forceSet(loader)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        loader.block::assets.forceSet(session.assets);loader.block::version.forceSet(session.version)
        NeoForgeCompositeModels.register("test:composite-behavior").use {
            val item=requireNotNull(ItemLoader(loader).loadItem(ResourceLocation.of("test:root")))
            val assembly=requireNotNull(item.assembly)
            assertEquals(assembly.children.getValue("red").textures?.get("0").toString(),"test:textures/block/red.png")
            assertEquals(assembly.children.getValue("blue").textures?.get("0").toString(),"test:textures/block/blue.png")
            val block=requireNotNull(loader.block.loadReference(ResourceLocation.of("test:root")))
            val apply=BlockStateApply.expand(SingleBlockStateApply(block));apply.load(gui.context.textures)
            val prototype=requireNotNull(item.load(gui.context.textures));gui.context.textures.prepareDummyTextures()
            val render=requireNotNull(apply.bake());val baked=prototype.bake()
            assertEquals(baked.getDisplay(DisplayPositions.GUI)?.translation?.y,.25f)
            val red=gui.context.textures.static.create(ResourceLocation.of("test:textures/block/red.png"))
            val blue=gui.context.textures.static.create(ResourceLocation.of("test:textures/block/blue.png"))
            val state=requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
            val consumer=Capture();val props=WorldRenderProps(Vec3f.EMPTY,consumer,null,arrayOfNulls(6),ByteArray(7) { -1 },ChunkMeshDetails.ALL,null)
            render.render(props,BlockPosition(0,0,0),state,null,null)
            assertEquals(consumer.faces.map { it.texture },listOf(red,red,blue,blue))
            val redFace=consumer.faces.single { it.texture===red && it.positions.filterIndexed { index,_ -> index%3==2 }.all { it==1f } }
            val blueFace=consumer.faces.single { it.texture===blue && it.positions.filterIndexed { index,_ -> index%3==2 }.all { it==1f } }
            for(index in 0..3) {
                val at=index*3
                assertEquals(blueFace.positions[at],1f-redFace.positions[at+1],.00001f)
                assertEquals(blueFace.positions[at+1],redFace.positions[at],.00001f)
            }
            assertTrue(redFace.uv.contentEquals(blueFace.uv),"Orientation must keep UVs attached to corners")
            consumer.faces.clear()
            val stack=ItemStack(requireNotNull(session.registries.item[ResourceLocation.of("minecraft:stone")]))
            baked.render(Vec3f.EMPTY,consumer,stack,null)
            assertEquals(consumer.faces.map { it.texture },listOf(blue,blue,red,red,blue,blue))
            assets.push(ResourceLocation.of("test:models/cycle.json"),"""{"parent":"test:cycle"}""")
            expectThrows(IllegalArgumentException::class.java) { loader.block.loadReference(ResourceLocation.of("test:cycle")) }
            assertSame(loader.block.loadReference(ResourceLocation.of("test:root")),block)
        }
    }
    @Test fun `composite format publication rejects invalid order visibility and transforms before loading children`() {
        val assets=MemoryAssetsManager();val resource=ResourceLocation.of("test:models/root.json")
        val data=ModelData.read("""{"loader":"neoforge:composite","children":{"a":{"elements":[]},"b":{"elements":[]}},"item_render_order":["b"]}""".byteInputStream())
        lateinit var lease: AutoCloseable
        ContributionPublication.shared.prepare {
            lease=NeoForgeCompositeModels.register("test:composite-publication")
            assertSame(BlockModelContributions.normalize("1.20.4",assets,resource,data),data)
        }
        try {
            expectThrows(IllegalArgumentException::class.java) { NeoForgeCompositeModels.register("test:composite-duplicate") }
            val normalized=BlockModelContributions.normalize("1.20.4",assets,resource,data)
            assertEquals(ItemModel.deserialize(null,normalized).assembly?.itemOrder,listOf("b"))
            val hidden=NeoForgeCompositeModels.normalize(data+mapOf("visibility" to mapOf("a" to false)))
            assertEquals(ItemModel.deserialize(null,hidden).assembly?.children?.keys,setOf("b"))
            for(bad in listOf(data+mapOf("children" to emptyMap<String,Any>()),data+mapOf("item_render_order" to listOf("missing")),
                data+mapOf("visibility" to mapOf("b" to false)),data+mapOf("visibility" to mapOf("a" to 1)),
                data+mapOf("unknown" to 1),data+mapOf("children" to mapOf("a" to mapOf("transform" to mapOf("scale" to 2)))))) {
                expectThrows(IllegalArgumentException::class.java) { NeoForgeCompositeModels.normalize(bad) }
            }
        } finally { lease.close() }
        assertSame(BlockModelContributions.normalize("1.20.4",assets,resource,data),data)
    }
    private data class Face(val texture: ShaderTexture,val positions: FloatArray,val uv: FloatArray)
    private class Capture : BlockVertexConsumer {
        val faces=mutableListOf<Face>()
        override fun addQuad(offset: Vec3f,positions: FaceVertexData,uv: PackedUVArray,texture: ShaderTexture,light: Int,tint: RGBColor,ao: IntArray) {
            faces+=Face(texture,positions.copyOf(),uv.raw.copyOf())
        }
    }
}
